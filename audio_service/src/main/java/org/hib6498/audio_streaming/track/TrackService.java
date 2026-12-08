package org.hib6498.audio_streaming.track;

import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.*;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler.FieldIssue;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.AfterCommit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class TrackService {
  static final int MAX_FAILURE_REASON_LENGTH = 1000;
  static final int MAX_TITLE_LENGTH = 255;
  static final int MAX_FEATURED_ARTISTS = 10;

  private final TrackRepository trackRepository;
  private final TrackUserService trackUserService;
  private final ObjectStorage objectStorage;
  private final UserService userService;
  private final ApplicationEventPublisher events;

  public TrackService(
      TrackRepository repo,
      TrackUserService trackUserService,
      ObjectStorage objectStorage,
      UserService userService,
      ApplicationEventPublisher events) {
    this.trackRepository = repo;
    this.trackUserService = trackUserService;
    this.objectStorage = objectStorage;
    this.userService = userService;
    this.events = events;
  }

  /**
   * The track, if the caller owns it. A track that is not READY does not exist for anyone else, so
   * they get a 404 and only the visible, published ones answer 403.
   */
  public TrackEntity requireOwned(Long trackId, Long callerId) {
    TrackEntity track =
        trackRepository.findByIdWithFeatures(trackId).orElseThrow(TrackService::trackNotFound);
    if (Objects.equals(ownerOf(track), callerId)) return track;
    if (track.getTrackStatus() != TrackStatus.READY) throw trackNotFound();
    throw new ForbiddenException("You do not own this track");
  }

  @Transactional
  public TrackEntity updateTrack(Long trackId, Long callerId, PatchTrackRequest patch) {
    TrackEntity track = requireOwned(trackId, callerId);
    Long ownerId = ownerOf(track);

    List<FieldIssue> issues = new ArrayList<>();
    String title = patch.hasTitle() ? validTitle(patch.title(), issues) : null;
    List<Long> featured =
        patch.hasFeaturedArtistIds()
            ? resolveFeaturedArtists(patch.featuredArtistIds(), ownerId, issues)
            : List.of();
    if (!patch.hasTitle() && !patch.hasFeaturedArtistIds()) {
      issues.add(new FieldIssue("body", "title or featuredArtistIds is required"));
    }
    if (!issues.isEmpty()) throw new ValidationFailedException(issues);

    if (patch.hasTitle()) track.setTitle(title);
    if (patch.hasFeaturedArtistIds()) {
      List<Long> everyone = new ArrayList<>();
      everyone.add(ownerId);
      everyone.addAll(featured);
      updateFeaturesForTrack(track, everyone, ownerId);
    }
    return track;
  }

  private static String validTitle(String title, List<FieldIssue> issues) {
    if (title == null) {
      issues.add(new FieldIssue("title", "must not be null"));
      return null;
    }
    String trimmed = title.strip();
    if (trimmed.isEmpty()) {
      issues.add(new FieldIssue("title", "must not be blank"));
    } else if (trimmed.length() > MAX_TITLE_LENGTH) {
      issues.add(new FieldIssue("title", "must be at most " + MAX_TITLE_LENGTH + " characters"));
    }
    return trimmed;
  }

  /** The ids to feature, or an empty list with the problems added to {@code issues}. */
  private List<Long> resolveFeaturedArtists(
      List<Long> ids, Long ownerId, List<FieldIssue> issues) {
    String field = "featuredArtistIds";
    if (ids == null) {
      issues.add(new FieldIssue(field, "must not be null; use [] to remove all featured artists"));
      return List.of();
    }
    if (ids.stream().anyMatch(Objects::isNull)) {
      issues.add(new FieldIssue(field, "must not contain null"));
      return List.of();
    }

    Set<Long> distinct = new LinkedHashSet<>(ids);
    if (distinct.size() > MAX_FEATURED_ARTISTS) {
      issues.add(
          new FieldIssue(field, "must contain at most " + MAX_FEATURED_ARTISTS + " distinct ids"));
      return List.of();
    }
    if (distinct.contains(ownerId)) {
      issues.add(new FieldIssue(field, "must not contain the owner"));
      return List.of();
    }
    if (distinct.isEmpty()) return List.of();

    Set<Long> known = userService.resolveKnown(new ArrayList<>(distinct));
    List<Long> unknown = distinct.stream().filter(id -> !known.contains(id)).toList();
    if (!unknown.isEmpty()) {
      issues.add(new FieldIssue(field, "unknown user ids: " + unknown));
      return List.of();
    }
    return new ArrayList<>(distinct);
  }

  @Transactional
  public void deleteTrack(Long trackId, Long callerId) {
    TrackEntity track = requireOwned(trackId, callerId);
    String artwork = track.getCoverArtKey();

    // Whoever keeps rows about this track (playlist entries, the upload session) removes them now,
    // in this transaction, before the track row itself goes.
    events.publishEvent(new TrackDeleted(trackId));
    trackRepository.delete(track);

    // Files go only once the rows are really gone: a leftover file is harmless, a row that points
    // at a deleted file is not.
    AfterCommit.run(() -> removeStoredFiles(trackId, artwork));
  }

  /** Both audio keys are removed because which of them exists depends on how far it got. */
  private void removeStoredFiles(Long trackId, String artwork) {
    deleteQuietly(trackId, () -> objectStorage.delete(StorageKeys.uploadObject(trackId)));
    deleteQuietly(trackId, () -> objectStorage.delete(StorageKeys.streamObject(trackId)));
    if (artwork != null) {
      deleteQuietly(trackId, () -> objectStorage.delete(StorageKey.assets(artwork)));
    }
  }

  private static void deleteQuietly(Long trackId, Runnable deletion) {
    try {
      deletion.run();
    } catch (RuntimeException e) {
      log.warn("Could not delete a stored file of deleted track {}", trackId, e);
    }
  }

  /** A new DRAFT track and its owner, in one transaction. Returns the new track's id. */
  @Transactional
  public Long createDraft(String title, Long ownerId) {
    TrackEntity track =
        trackRepository.save(new TrackEntity().setTrackStatus(TrackStatus.DRAFT).setTitle(title));
    trackUserService.saveFeaturesForTrack(track, List.of(ownerId), ownerId);
    return track.getTrackId();
  }

  public boolean isOwner(Long trackId, Long userId) {
    return trackUserService.isOwner(trackId, userId);
  }

  @Transactional(readOnly = true)
  public TrackStatus statusOf(Long trackId) {
    return trackRepository
        .findById(trackId)
        .orElseThrow(TrackService::trackNotFound)
        .getTrackStatus();
  }

  /** The file has been uploaded and the transcode job is about to be sent: DRAFT to ENCODING. */
  @Transactional
  public void markEncoding(Long trackId) {
    TrackEntity track = trackRepository.findById(trackId).orElseThrow(TrackService::trackNotFound);
    if (track.getTrackStatus() != TrackStatus.DRAFT) {
      throw new IllegalStateException(
          "Track " + trackId + " is " + track.getTrackStatus() + ", expected DRAFT");
    }
    track.setTrackStatus(TrackStatus.ENCODING);
  }

  /** The worker finished: the track is playable from {@code streamKey}. */
  @Transactional
  public TrackEntity markCompleteTrackUpload(Long trackId, String streamKey) {
    TrackEntity trackEntity =
        trackRepository
            .findById(trackId)
            .orElseThrow(
                () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "No track entry found."));
    trackEntity.setTrackStatus(TrackStatus.READY);
    trackEntity.setStreamKey(streamKey);
    trackEntity.setFailureReason(null);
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

  @Transactional
  public List<TrackUserEntity> updateFeaturesForTrack(
      TrackEntity track, List<Long> userIds, Long ownerId) {

    track.getFeatures().clear();
    trackRepository.flush(); // gotta force this or it will raise NonUniqueObjectException

    List<TrackUserEntity> features =
        userIds.stream()
            .map(userId ->
                TrackUserEntity.of(
                    track,
                    userId,
                    Objects.equals(userId, ownerId) ? TrackRole.OWNER : TrackRole.FEATURE))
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

  private static Long ownerOf(TrackEntity track) {
    return TrackOwners.ownerOf(track.getFeatures())
        .orElseThrow(
            () -> new IllegalStateException("Track " + track.getTrackId() + " has no owner"));
  }

  private static NotFoundException trackNotFound() {
    return new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found.");
  }
}
