package org.hib6498.audio_streaming.upload;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.store.StorageStatusEntity;
import org.hib6498.audio_streaming.store.StorageStatusRepository;
import org.hib6498.audio_streaming.store.UploadStatus;
import org.hib6498.audio_streaming.store.UploadTicket;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackEventProducer;
import org.hib6498.audio_streaming.track.TrackService;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.track.TrackUserService;
import org.hib6498.audio_streaming.track.dtos.TrackProcessEvent;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UploadService {
  /** How long the client has to send the file. */
  static final Duration UPLOAD_VALIDITY = Duration.ofMinutes(20);

  private final TrackService trackService;
  private final TrackUserService trackUserService;
  private final ObjectStorage objectStorage;
  private final StorageStatusRepository storageStatusRepository;
  private final TrackEventProducer trackEventProducer;
  private final AudioUploadLimits limits;
  private final Clock clock;

  public UploadService(
      TrackService trackService,
      TrackUserService trackUserService,
      ObjectStorage objectStorage,
      StorageStatusRepository storageStatusRepository,
      TrackEventProducer trackEventProducer,
      AudioUploadLimits limits,
      Clock clock) {
    this.trackService = trackService;
    this.trackUserService = trackUserService;
    this.objectStorage = objectStorage;
    this.storageStatusRepository = storageStatusRepository;
    this.trackEventProducer = trackEventProducer;
    this.limits = limits;
    this.clock = clock;
  }

  /** One transaction, so a draft track can never exist without its owner or its upload. */
  @Transactional
  public CreateUploadResponse start(UserInfoEntity owner, CreateUploadRequest request) {
    enforceLimits(request);

    TrackEntity track = trackService.initializeTrackInfo(request.title());
    trackUserService.saveFeaturesForTrack(track, List.of(owner), owner.getUserId());

    StorageKey key = StorageKeys.uploadObject(track.getTrackId());
    UploadTicket ticket =
        objectStorage.createUploadTicket(
            key, request.contentType(), request.sizeBytes(), UPLOAD_VALIDITY);
    StorageStatusEntity upload =
        storageStatusRepository.save(
            new StorageStatusEntity()
                .setStatus(UploadStatus.PENDING)
                .setTrack(track)
                .setS3Key(key.path())
                .setContentType(request.contentType())
                .setSizeBytes(request.sizeBytes())
                .setExpiresAt(Timestamp.from(ticket.expiresAt())));
    track.setStore(upload);

    return new CreateUploadResponse(
        upload.getId(),
        track.getTrackId(),
        ticket.url().toString(),
        "PUT",
        ticket.headers(),
        ticket.expiresAt());
  }

  @Transactional(readOnly = true)
  public UploadStatusResponse get(Long uploadId, Long callerId) {
    StorageStatusEntity upload = ownedBy(storageStatusRepository.findById(uploadId), callerId);
    TrackEntity track = upload.getTrack();
    Instant expiresAt = upload.getExpiresAt().toInstant();
    return new UploadStatusResponse(
        upload.getId(),
        track.getTrackId(),
        UploadState.of(upload.getStatus(), expiresAt, Instant.now(clock)),
        track.getTrackStatus(),
        expiresAt);
  }

  @Transactional
  public CompleteUploadResponse complete(Long uploadId, Long callerId) {
    StorageStatusEntity upload =
        ownedBy(storageStatusRepository.findByIdForUpdate(uploadId), callerId);
    TrackEntity track = upload.getTrack();

    if (upload.getStatus() == UploadStatus.PENDING) {
      Instant expiresAt = upload.getExpiresAt().toInstant();
      if (UploadState.of(upload.getStatus(), expiresAt, Instant.now(clock))
          == UploadState.EXPIRED) {
        throw new ApiException(ErrorCode.UPLOAD_EXPIRED, ErrorCode.UPLOAD_EXPIRED.defaultDetail());
      }
      if (track.getTrackStatus() != TrackStatus.DRAFT) {
        throw new IllegalStateException(
            "Upload "
                + upload.getId()
                + " is pending but track "
                + track.getTrackId()
                + " is "
                + track.getTrackStatus());
      }

      requireUploadedObject(upload);

      upload.setStatus(UploadStatus.COMPLETED);
      track.setTrackStatus(TrackStatus.ENCODING);
      // A broker failure here rolls the change back, so the client can safely call again.
      trackEventProducer.sendTrackProcessEvent(
          new TrackProcessEvent(
              track.getTrackId(), upload.getS3Key(), StorageKeys.streamKey(track.getTrackId())));
    }

    return new CompleteUploadResponse(track.getTrackId(), track.getTrackStatus());
  }

  /**
   * The client says it is done; storage is asked whether it really is. Nothing is changed when the
   * file is missing or is not the declared size, so the client can finish the upload and try again.
   */
  private void requireUploadedObject(StorageStatusEntity upload) {
    Optional<ObjectInfo> stored = objectStorage.stat(StorageKey.tracks(upload.getS3Key()));
    if (stored.isEmpty() || stored.get().sizeBytes() != upload.getSizeBytes()) {
      throw new ApiException(
          ErrorCode.UPLOAD_OBJECT_MISSING, ErrorCode.UPLOAD_OBJECT_MISSING.defaultDetail());
    }
  }

  private void enforceLimits(CreateUploadRequest request) {
    List<FieldIssue> issues = new ArrayList<>();
    if (!limits.allowedContentTypes().contains(request.contentType())) {
      issues.add(
          new FieldIssue(
              "contentType", "must be one of: " + String.join(", ", limits.allowedContentTypes())));
    }
    if (request.sizeBytes() > limits.maxSizeBytes()) {
      issues.add(
          new FieldIssue("sizeBytes", "must not exceed " + limits.maxSizeBytes() + " bytes"));
    }
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);
  }

  private StorageStatusEntity ownedBy(Optional<StorageStatusEntity> found, Long callerId) {
    StorageStatusEntity upload = found.orElseThrow(UploadService::notFound);
    TrackEntity track = upload.getTrack();
    // Someone else's upload answers exactly like a missing one, so ids cannot be probed.
    if (track == null || !trackUserService.isOwner(track.getTrackId(), callerId)) {
      throw notFound();
    }
    return upload;
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.UPLOAD_NOT_FOUND, "The upload was not found.");
  }
}
