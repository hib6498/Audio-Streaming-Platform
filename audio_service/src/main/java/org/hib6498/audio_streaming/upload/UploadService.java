package org.hib6498.audio_streaming.upload;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.store.UploadTicket;
import org.hib6498.audio_streaming.track.TrackLifecycle;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.hib6498.audio_streaming.upload.domain.UploadSession;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class UploadService {
  /** How long the client has to send the file. */
  static final Duration UPLOAD_VALIDITY = Duration.ofMinutes(20);

  private final TrackLifecycle tracks;
  private final ObjectStorage objectStorage;
  private final StorageStatusRepository storageStatusRepository;
  private final TranscodeJobPublisher jobs;
  private final UserService userService;
  private final AudioUploadLimits limits;
  private final Clock clock;
  private final TransactionTemplate transaction;

  public UploadService(
      TrackLifecycle tracks,
      ObjectStorage objectStorage,
      StorageStatusRepository storageStatusRepository,
      TranscodeJobPublisher jobs,
      UserService userService,
      AudioUploadLimits limits,
      Clock clock,
      TransactionTemplate transaction) {
    this.tracks = tracks;
    this.objectStorage = objectStorage;
    this.storageStatusRepository = storageStatusRepository;
    this.jobs = jobs;
    this.userService = userService;
    this.limits = limits;
    this.clock = clock;
    this.transaction = transaction;
  }

  /**
   * Starts an upload for the caller. The caller must be a known user, which may mean a call to
   * auth_service, so that is settled first and no database transaction is open (nor a connection
   * held) while it runs. The draft track, its owner and the upload session are then written in
   * one transaction: a draft can never exist without its owner or its upload.
   */
  public CreateUploadResponse start(Long callerId, CreateUploadRequest request) {
    userService.ensureKnown(callerId);
    // A request that breaks the limits never opens a transaction.
    limits.toPolicy().require(request.contentType(), request.sizeBytes());
    return transaction.execute(status -> startInTransaction(callerId, request));
  }

  private CreateUploadResponse startInTransaction(Long ownerId, CreateUploadRequest request) {
    Long trackId = tracks.createDraft(request.title(), ownerId);

    StorageKey key = StorageKeys.uploadObject(trackId);
    UploadTicket ticket =
        objectStorage.createUploadTicket(
            key, request.contentType(), request.sizeBytes(), UPLOAD_VALIDITY);
    UploadSession session =
        UploadSession.start(
            trackId, key.path(), request.contentType(), request.sizeBytes(), ticket.expiresAt());
    StorageStatusEntity upload =
        storageStatusRepository.save(UploadSessionMapper.toNewEntity(session));

    return new CreateUploadResponse(
        upload.getId(),
        trackId,
        ticket.url().toString(),
        "PUT",
        ticket.headers(),
        ticket.expiresAt());
  }

  @Transactional(readOnly = true)
  public UploadStatusResponse get(Long uploadId, Long callerId) {
    StorageStatusEntity upload = ownedBy(storageStatusRepository.findById(uploadId), callerId);
    UploadSession session = UploadSessionMapper.toDomain(upload);
    return new UploadStatusResponse(
        upload.getId(),
        session.trackId(),
        session.state(Instant.now(clock)),
        tracks.statusOf(session.trackId()),
        session.expiresAt());
  }

  @Transactional
  public CompleteUploadResponse complete(Long uploadId, Long callerId) {
    StorageStatusEntity upload =
        ownedBy(storageStatusRepository.findByIdForUpdate(uploadId), callerId);
    UploadSession session = UploadSessionMapper.toDomain(upload);
    Long trackId = session.trackId();

    // The session knows the rules (not expired, the file is there and the right size); a repeat
    // call finds it already completed and changes nothing.
    if (session.complete(Instant.now(clock), () -> storedSize(session))) {
      // Refused by the track (409) when it is not a draft, which undoes everything in here.
      tracks.markEncoding(trackId);
      UploadSessionMapper.writeBack(session, upload);
      upload.setCompletedAt(Timestamp.from(clock.instant()));
      // Goes to the outbox, in this transaction: the job exists exactly when the track is ENCODING,
      // and the relay sends it once this has committed (so the broker is not needed right now).
      jobs.publish(
          TrackProcessEvent.of(trackId, session.objectKey(), StorageKeys.streamKey(trackId)));
    }

    return new CompleteUploadResponse(trackId, tracks.statusOf(trackId));
  }

  /** The size of the uploaded file, if storage has it. */
  private OptionalLong storedSize(UploadSession session) {
    Optional<ObjectInfo> stored = objectStorage.stat(StorageKey.tracks(session.objectKey()));
    return stored.isPresent() ? OptionalLong.of(stored.get().sizeBytes()) : OptionalLong.empty();
  }

  private StorageStatusEntity ownedBy(Optional<StorageStatusEntity> found, Long callerId) {
    StorageStatusEntity upload = found.orElseThrow(UploadService::notFound);
    // Someone else's upload answers exactly like a missing one, so ids cannot be probed.
    if (!tracks.isOwner(upload.getTrackId(), callerId)) {
      throw notFound();
    }
    return upload;
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.UPLOAD_NOT_FOUND, "The upload was not found.");
  }
}
