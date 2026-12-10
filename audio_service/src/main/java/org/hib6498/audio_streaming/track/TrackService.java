package org.hib6498.audio_streaming.track;

import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.*;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.track.domain.Track;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.AfterCommit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class TrackService {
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
   * The track, if the caller owns it. A track the caller may not see yet answers as missing; one
   * they can see but do not own answers 403. The domain decides which ({@link
   * Track#requireOwnedBy}).
   */
  public TrackEntity requireOwned(Long trackId, Long callerId) {
    TrackEntity entity = load(trackId);
    TrackDomainMapper.toDomain(entity).requireOwnedBy(callerId);
    return entity;
  }

  @Transactional
  public TrackEntity updateTrack(Long trackId, Long callerId, PatchTrackRequest patch) {
    TrackEntity entity = requireOwned(trackId, callerId);
    Track track = TrackDomainMapper.toDomain(entity);

    // Every problem is reported together: the domain's own checks, then the one the domain cannot
    // make (do these users exist?).
    List<Issue> issues = new ArrayList<>();
    if (patch.hasTitle()) issues.addAll(Track.titleIssues(patch.title()));
    List<Long> featured = List.of();
    if (patch.hasFeaturedArtistIds()) {
      List<Issue> structural = Track.featuredArtistIssues(patch.featuredArtistIds(), track.ownerId());
      issues.addAll(structural);
      if (structural.isEmpty()) featured = knownFeaturedArtists(patch.featuredArtistIds(), issues);
    }
    if (!patch.hasTitle() && !patch.hasFeaturedArtistIds()) {
      issues.add(new Issue("body", "title or featuredArtistIds is required"));
    }
    if (!issues.isEmpty()) throw new InvalidInputException(issues);

    if (patch.hasTitle()) track.rename(patch.title());
    if (patch.hasFeaturedArtistIds()) {
      track.replaceFeaturedArtists(featured);
      List<Long> everyone = new ArrayList<>();
      everyone.add(track.ownerId());
      everyone.addAll(track.featuredArtistIds());
      updateFeaturesForTrack(entity, everyone, track.ownerId());
    }
    TrackDomainMapper.writeBack(track, entity);
    return entity;
  }

  /** The distinct ids to feature, or an empty list with a problem added if any user is unknown. */
  private List<Long> knownFeaturedArtists(List<Long> ids, List<Issue> issues) {
    Set<Long> distinct = new LinkedHashSet<>(ids);
    if (distinct.isEmpty()) return List.of();

    Set<Long> known = userService.resolveKnown(new ArrayList<>(distinct));
    List<Long> unknown = distinct.stream().filter(id -> !known.contains(id)).toList();
    if (!unknown.isEmpty()) {
      issues.add(new Issue("featuredArtistIds", "unknown user ids: " + unknown));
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

  // ---------------------------------------------------------------- for the upload module

  /** A new DRAFT track and its owner, in one transaction. Returns the new track's id. */
  @Transactional
  public Long createDraft(String title, Long ownerId) {
    Track draft = Track.draft(title, ownerId);
    TrackEntity entity = new TrackEntity();
    TrackDomainMapper.writeBack(draft, entity);
    entity = trackRepository.save(entity);
    trackUserService.saveFeaturesForTrack(entity, List.of(ownerId), ownerId);
    return entity.getTrackId();
  }

  /** Whether the user owns the track. The rule is the domain's; a missing track has no owner. */
  @Transactional(readOnly = true)
  public boolean isOwner(Long trackId, Long userId) {
    return trackRepository
        .findByIdWithFeatures(trackId)
        .map(entity -> TrackDomainMapper.toDomain(entity).isOwnedBy(userId))
        .orElse(false);
  }

  @Transactional(readOnly = true)
  public TrackStatus statusOf(Long trackId) {
    return load(trackId).getTrackStatus();
  }

  /** The file has been uploaded and the transcode job is about to be sent: DRAFT to ENCODING. */
  @Transactional
  public void markEncoding(Long trackId) {
    TrackEntity entity = load(trackId);
    Track track = TrackDomainMapper.toDomain(entity);
    track.startEncoding();
    TrackDomainMapper.writeBack(track, entity);
  }

  /**
   * The worker finished: the track is playable from {@code streamKey}. The same result arriving
   * again changes nothing. A track that cannot become ready from where it is throws.
   */
  @Transactional
  public TrackEntity markCompleteTrackUpload(Long trackId, String streamKey) {
    TrackEntity entity = load(trackId);
    Track track = TrackDomainMapper.toDomain(entity);
    if (track.completeTranscode(streamKey)) {
      TrackDomainMapper.writeBack(track, entity);
      return trackRepository.save(entity);
    }
    log.info("Ignoring a repeated finished result for track {}", trackId);
    return entity;
  }

  /**
   * Called when the transcoder reports a failure. Only an ENCODING track can fail: a late or
   * duplicate FAILED message must never downgrade a track that is already READY.
   */
  @Transactional
  public TrackEntity markTrackFailed(Long trackId, String reason) {
    TrackEntity entity = load(trackId);
    Track track = TrackDomainMapper.toDomain(entity);
    if (!track.failTranscode(reason)) {
      log.warn(
          "Ignoring FAILED result for track {} because its status is {}",
          trackId,
          track.status());
      return entity;
    }
    TrackDomainMapper.writeBack(track, entity);
    return trackRepository.save(entity);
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

  private TrackEntity load(Long trackId) {
    return trackRepository
        .findByIdWithFeatures(trackId)
        .orElseThrow(
            () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found."));
  }
}
