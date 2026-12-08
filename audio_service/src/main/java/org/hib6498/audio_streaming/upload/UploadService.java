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
import org.hib6498.audio_streaming.store.UploadTicket;
import org.hib6498.audio_streaming.track.TrackService;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.TrackProcessEvent;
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
    enforceLimits(request);

    Long trackId = trackService.createDraft(request.title(), ownerId);

    StorageKey key = StorageKeys.uploadObject(trackId);
    UploadTicket ticket =
        objectStorage.createUploadTicket(
            key, request.contentType(), request.sizeBytes(), UPLOAD_VALIDITY);
    StorageStatusEntity upload =
        storageStatusRepository.save(
            new StorageStatusEntity()
                .setStatus(UploadStatus.PENDING)
                .setTrackId(trackId)
                .setS3Key(key.path())
                .setContentType(request.contentType())
                .setSizeBytes(request.sizeBytes())
                .setExpiresAt(Timestamp.from(ticket.expiresAt())));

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
    Instant expiresAt = upload.getExpiresAt().toInstant();
    return new UploadStatusResponse(
        upload.getId(),
        upload.getTrackId(),
        UploadState.of(upload.getStatus(), expiresAt, Instant.now(clock)),
        trackService.statusOf(upload.getTrackId()),
        expiresAt);
  }

  @Transactional
  public CompleteUploadResponse complete(Long uploadId, Long callerId) {
    StorageStatusEntity upload =
        ownedBy(storageStatusRepository.findByIdForUpdate(uploadId), callerId);
    Long trackId = upload.getTrackId();

    if (upload.getStatus() == UploadStatus.PENDING) {
      Instant expiresAt = upload.getExpiresAt().toInstant();
      if (UploadState.of(upload.getStatus(), expiresAt, Instant.now(clock))
          == UploadState.EXPIRED) {
        throw new ApiException(ErrorCode.UPLOAD_EXPIRED, ErrorCode.UPLOAD_EXPIRED.defaultDetail());
      }

      TrackStatus trackStatus = trackService.statusOf(trackId);
      if (trackStatus != TrackStatus.DRAFT) {
        throw new IllegalStateException(
            "Upload " + upload.getId() + " is pending but track " + trackId + " is " + trackStatus);
      }

      requireUploadedObject(upload);

      upload.setStatus(UploadStatus.COMPLETED);
      trackService.markEncoding(trackId);
      // A broker failure here rolls the change back, so the client can safely call again.
      trackEventProducer.sendTrackProcessEvent(
          new TrackProcessEvent(trackId, upload.getS3Key(), StorageKeys.streamKey(trackId)));
    }

    return new CompleteUploadResponse(trackId, trackService.statusOf(trackId));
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
