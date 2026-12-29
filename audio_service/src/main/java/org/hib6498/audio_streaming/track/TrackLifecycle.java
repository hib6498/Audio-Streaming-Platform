package org.hib6498.audio_streaming.track;

import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.track.domain.Track;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the catalog offers the upload module: the steps of a track's life that ingestion drives (a
 * new draft, the file arrived, the transcoder answered). Nothing here hands out an entity, and
 * every rule is the domain's ({@link Track}); this class loads, asks and writes back. The owner's
 * own operations (edit, delete) are {@link TrackService}.
 */
@Slf4j
@Service
public class TrackLifecycle {
  private final TrackRepository trackRepository;
  private final TrackUserService trackUserService;
  private final ObjectStorage objectStorage;
  private final ApplicationEventPublisher events;
  private final ResponseCache responseCache;

  public TrackLifecycle(
      TrackRepository trackRepository,
      TrackUserService trackUserService,
      ObjectStorage objectStorage,
      ApplicationEventPublisher events,
      ResponseCache responseCache) {
    this.responseCache = responseCache;
    this.trackRepository = trackRepository;
    this.trackUserService = trackUserService;
    this.objectStorage = objectStorage;
    this.events = events;
  }

  /** A new DRAFT track and its owner, in the caller's transaction. Returns the new track's id. */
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
  public void markReady(Long trackId, String streamKey) {
    TrackEntity entity = load(trackId);
    Track track = TrackDomainMapper.toDomain(entity);
    if (track.completeTranscode(streamKey)) {
      TrackDomainMapper.writeBack(track, entity);
      trackRepository.save(entity);
      responseCache.invalidate(Generation.TRACKS);
      events.publishEvent(new TrackPublished(trackId));
      return;
    }
    log.info("Ignoring a repeated finished result for track {}", trackId);
  }

  /**
   * The transcoder reported a failure. Only an ENCODING track can fail: a late or duplicate FAILED
   * message must never downgrade a track that is already READY.
   */
  @Transactional
  public void markFailed(Long trackId, String reason) {
    TrackEntity entity = load(trackId);
    Track track = TrackDomainMapper.toDomain(entity);
    if (!track.failTranscode(reason)) {
      log.warn(
          "Ignoring FAILED result for track {} because its status is {}", trackId, track.status());
      return;
    }
    TrackDomainMapper.writeBack(track, entity);
    trackRepository.save(entity);
  }

  /**
   * Removes a track that never got past DRAFT, with everything that belongs to it (the upload
   * session, through the same event a delete uses, and the stored files once this has committed).
   * Returns false, and changes nothing, when there is no such track or it is no longer a draft.
   */
  @Transactional
  public boolean discardDraft(Long trackId) {
    Optional<TrackEntity> found = trackRepository.findByIdWithFeatures(trackId);
    if (found.isEmpty() || found.get().getTrackStatus() != TrackStatus.DRAFT) {
      return false;
    }
    TrackEntity track = found.get();
    events.publishEvent(new TrackDeleted(trackId));
    trackRepository.delete(track);
    TrackStoredFiles.removeAfterCommit(objectStorage, trackId, track.getCoverArtKey());
    return true;
  }

  private TrackEntity load(Long trackId) {
    return trackRepository
        .findByIdWithFeatures(trackId)
        .orElseThrow(
            () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found."));
  }
}
