package org.hib6498.audio_streaming.upload;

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
import org.hib6498.audio_streaming.track.TrackService;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.hib6498.audio_streaming.upload.domain.UploadSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UploadService {
  /** How long the client has to send the file. */
  static final Duration UPLOAD_VALIDITY = Duration.ofMinutes(20);

  private final TrackService trackService;
  private final ObjectStorage objectStorage;
  private final StorageStatusRepository storageStatusRepository;
  private final TrackEventProducer trackEventProducer;
  private final AudioUploadLimits limits;
  private final Clock clock;

  public UploadService(
      TrackService trackService,
      ObjectStorage objectStorage,
      StorageStatusRepository storageStatusRepository,
      TrackEventProducer trackEventProducer,
      AudioUploadLimits limits,
      Clock clock) {
    this.trackService = trackService;
    this.objectStorage = objectStorage;
    this.storageStatusRepository = storageStatusRepository;
    this.trackEventProducer = trackEventProducer;
    this.limits = limits;
    this.clock = clock;
  }

  /** One transaction, so a draft track can never exist without its owner or its upload. */
  @Transactional
  public CreateUploadResponse start(Long ownerId, CreateUploadRequest request) {
    limits.toPolicy().require(request.contentType(), request.sizeBytes());

    Long trackId = trackService.createDraft(request.title(), ownerId);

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
        trackService.statusOf(session.trackId()),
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
      trackService.markEncoding(trackId);
      UploadSessionMapper.writeBack(session, upload);
      // A broker failure here rolls the change back, so the client can safely call again.
      trackEventProducer.sendTrackProcessEvent(
          TrackProcessEvent.of(trackId, session.objectKey(), StorageKeys.streamKey(trackId)));
    }

    return new CompleteUploadResponse(trackId, trackService.statusOf(trackId));
  }

  /** The size of the uploaded file, if storage has it. */
  private OptionalLong storedSize(UploadSession session) {
    Optional<ObjectInfo> stored = objectStorage.stat(StorageKey.tracks(session.objectKey()));
    return stored.isPresent() ? OptionalLong.of(stored.get().sizeBytes()) : OptionalLong.empty();
  }

  private StorageStatusEntity ownedBy(Optional<StorageStatusEntity> found, Long callerId) {
    StorageStatusEntity upload = found.orElseThrow(UploadService::notFound);
    // Someone else's upload answers exactly like a missing one, so ids cannot be probed.
    if (!trackService.isOwner(upload.getTrackId(), callerId)) {
      throw notFound();
    }
    return upload;
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.UPLOAD_NOT_FOUND, "The upload was not found.");
  }
}
