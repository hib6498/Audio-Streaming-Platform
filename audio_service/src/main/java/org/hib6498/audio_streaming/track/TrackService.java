package org.hib6498.audio_streaming.track;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.PlaylistService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.store.StorageStatusEntity;
import org.hib6498.audio_streaming.track.dtos.UpdateTrackMetadataRequest;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class TrackService {
  static final int MAX_FAILURE_REASON_LENGTH = 1000;

  private final TrackRepository trackRepository;
  private final StorageService storageService;
  private final UserService userService;
  private final S3StorageService s3StorageService;
  private final PlaylistService playlistService;

  public TrackService(
      TrackRepository repo,
      StorageService storageService,
      UserService userService,
      S3StorageService s3StorageService,
      PlaylistService playlistService) {
    this.trackRepository = repo;
    this.storageService = storageService;
    this.userService = userService;
    this.s3StorageService = s3StorageService;
    this.playlistService = playlistService;
  }

  private static void assertOwner(TrackEntity track, Long userId) {
    Long ownerId =
        track.getFeatures().stream()
            .filter(feature -> feature.getRole() == TrackRole.OWNER)
            .findAny()
            .orElseThrow(
                () -> new IllegalStateException("Track " + track.getTrackId() + " has no owner"))
            .getUserInfo()
            .getUserId();
    if (!Objects.equals(ownerId, userId)) throw new ForbiddenException("You do not own this track");
  }

  @Transactional
  public TrackEntity saveTrackMetadata(
      UserInfoEntity userInfoEntity, UpdateTrackMetadataRequest detailsDTO, Long trackId) {
    TrackEntity track =
        trackRepository
            .findByIdWithFeatures(trackId)
            .orElseThrow(() ->
                new NotFoundException(
                    ErrorCode.TRACK_NOT_FOUND, "Track doesn't exist for given is"));

    // Authorize BEFORE any side effect (file write, feature rewrite).
    assertOwner(track, userInfoEntity.getUserId());

    String artworkSavedUri = "";
    if (detailsDTO.coverArt() != null) {
      artworkSavedUri = storageService.saveArtwork(detailsDTO.coverArt());
    }

    if (detailsDTO.featureIds().isPresent()) {
      List<UserInfoEntity> features = new ArrayList<>();
      features.add(userInfoEntity);
      features.addAll(userService.gatherUsersInfo(detailsDTO.featureIds().get().stream().toList()));
      updateFeaturesForTrack(track, features, userInfoEntity.getUserId());
    }
    track.setTitle(detailsDTO.trackName());

    if (!artworkSavedUri.isBlank()) {
      track.setCoverArt(artworkSavedUri);
    }

    return track;
  }

  public TrackEntity initializeTrackInfo(String title) {
    TrackEntity trackEntity = new TrackEntity().setTrackStatus(TrackStatus.DRAFT).setTitle(title);
    return trackRepository.save(trackEntity);
  }

  @Transactional
  public TrackEntity markCompleteTrackUpload(Long trackId, String s3Key) {
    TrackEntity trackEntity =
        trackRepository
            .findByIdWithStore(trackId)
            .orElseThrow(
                () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No track entry found."));
    trackEntity.setTrackStatus(TrackStatus.READY);
    trackEntity.getStore().setS3Key(s3Key);
    trackEntity.setFailureReason(null);
    return trackRepository.save(trackEntity);
  }

  @Transactional
  public TrackEntity markTrackEncoding(Long trackId, Long uploadId, Long callerId) {
    TrackEntity trackEntity =
        trackRepository
            .findByIdWithFeatures(trackId)
            .orElseThrow(
                () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No track entry found."));

    assertOwner(trackEntity, callerId);

    StorageStatusEntity store = trackEntity.getStore();
    if (store == null || !Objects.equals(store.getId(), uploadId)) {
      throw new ForbiddenException("This upload does not belong to the track");
    }

    trackEntity.setTrackStatus(TrackStatus.ENCODING);
    return trackRepository.save(trackEntity);
  }

  public TrackEntity getTrack(Long trackId) {
    TrackEntity trackEntity =
        trackRepository
            .findById(trackId)
            .orElseThrow(
                () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No tracks found."));
    if (trackEntity.getTrackStatus() == TrackStatus.FAILED)
      throw new ForbiddenException("Track processing failed");
    if (trackEntity.getTrackStatus() != TrackStatus.READY)
      throw new ForbiddenException("Track is not yet ready");

    return trackEntity;
  }

  public TrackEntity getTrackWithStore(Long trackId) {
    return trackRepository
        .findByIdWithStore(trackId)
        .orElseThrow(() -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No tracks found."));
  }

  @Transactional
  public void deleteTrack(Long trackId, UserInfoEntity user) {
    TrackEntity track =
        trackRepository
            .findByIdWithFeatures(trackId)
            .orElseThrow(
                () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "Track not found."));

    UserInfoEntity owner =
        track.getFeatures().stream()
            .filter(trackUserEntity -> trackUserEntity.getRole() == TrackRole.OWNER)
            .findAny()
            .orElseThrow(
                () -> new RuntimeException("You fckd up the logic and now there is no owner"))
            .getUserInfo();
    if (!Objects.equals(owner.getUserId(), user.getUserId()))
      throw new ForbiddenException("You do not own this track");

    s3StorageService.deleteObject(track.getStore().getS3Key());
    playlistService.deleteTrackInstances(track);
    trackRepository.delete(track);
  }

  @Transactional
  public List<TrackUserEntity> updateFeaturesForTrack(
      TrackEntity track, List<UserInfoEntity> featuresInfo, Long ownerId) {

    track.getFeatures().clear();
    trackRepository.flush(); // gotta force this or it will raise NonUniqueObjectException

    List<TrackUserEntity> features =
        featuresInfo.stream()
            .map(user ->
                new TrackUserEntity()
                    .setKey(
                        new TrackUserKey()
                            .setTrackId(track.getTrackId())
                            .setUserId(user.getUserId()))
                    .setTrack(track)
                    .setRole(
                        Objects.equals(user.getUserId(), ownerId)
                            ? TrackRole.OWNER
                            : TrackRole.FEATURE)
                    .setUserInfo(user))
            .toList();

    track.getFeatures().addAll(features);
    return track.getFeatures();
  }

  /**
   * Called when the transcoder reports a failure. Only an ENCODING track can fail: a late or
   * duplicate FAILED message must never downgrade a track that is already READY.
   */
  @Transactional
  public TrackEntity markTrackFailed(Long trackId, String reason) {
    TrackEntity track =
        trackRepository
            .findById(trackId)
            .orElseThrow(
                () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No track entry found."));

    if (track.getTrackStatus() != TrackStatus.ENCODING) {
      log.warn(
          "Ignoring FAILED result for track {} because its status is {}",
          trackId,
          track.getTrackStatus());
      return track;
    }

    track.setTrackStatus(TrackStatus.FAILED);
    track.setFailureReason(truncate(reason));
    return trackRepository.save(track);
  }

  /** The reason comes from another process: never trust its length. */
  private static String truncate(String reason) {
    if (reason == null || reason.length() <= MAX_FAILURE_REASON_LENGTH) return reason;
    return reason.substring(0, MAX_FAILURE_REASON_LENGTH);
  }
}
