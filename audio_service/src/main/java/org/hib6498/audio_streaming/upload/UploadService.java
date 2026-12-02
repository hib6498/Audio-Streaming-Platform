package org.hib6498.audio_streaming.upload;

import java.net.URL;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.exceptions.ValidationFailedException;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.store.StorageStatusEntity;
import org.hib6498.audio_streaming.store.StorageStatusRepository;
import org.hib6498.audio_streaming.store.UploadStatus;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackEventProducer;
import org.hib6498.audio_streaming.track.TrackService;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.hib6498.audio_streaming.track.TrackUserService;
import org.hib6498.audio_streaming.track.dtos.TrackProcessEvent;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UploadService {
  private final TrackService trackService;
  private final TrackUserService trackUserService;
  private final S3StorageService s3StorageService;
  private final StorageStatusRepository storageStatusRepository;
  private final TrackEventProducer trackEventProducer;
  private final AudioUploadLimits limits;
  private final Clock clock;

  public UploadService(
      TrackService trackService,
      TrackUserService trackUserService,
      S3StorageService s3StorageService,
      StorageStatusRepository storageStatusRepository,
      TrackEventProducer trackEventProducer,
      AudioUploadLimits limits,
      Clock clock) {
    this.trackService = trackService;
    this.trackUserService = trackUserService;
    this.s3StorageService = s3StorageService;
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
    Pair<StorageStatusEntity, URL> signed =
        s3StorageService.generatePresignedUrlForTrackUpload(
            track, request.contentType(), request.sizeBytes());

    StorageStatusEntity upload = signed.getFirst();
    return new CreateUploadResponse(
        upload.getId(),
        track.getTrackId(),
        signed.getSecond().toString(),
        "PUT",
        Map.of("Content-Type", request.contentType()),
        upload.getExpiresAt().toInstant());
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

      upload.setStatus(UploadStatus.COMPLETED);
      track.setTrackStatus(TrackStatus.ENCODING);
      // A broker failure here rolls the change back, so the client can safely call again.
      trackEventProducer.sendTrackProcessEvent(
          new TrackProcessEvent(
              track.getTrackId(), upload.getS3Key(), StorageKeys.streamKey(track.getTrackId())));
    }

    return new CompleteUploadResponse(track.getTrackId(), track.getTrackStatus());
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
