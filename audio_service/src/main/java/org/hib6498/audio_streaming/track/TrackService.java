package org.hib6498.audio_streaming.track;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.track.domain.Track;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.AfterCommit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What the owner of a track can do with it: change its details and delete it. Each public method is
 * one business operation and holds its own transaction boundary. The steps of a track's life that
 * the upload module drives are {@link TrackLifecycle}; who may see it is {@link TrackQueryService}.
 */
@Slf4j
@Service
public class TrackService {
  private final TrackRepository trackRepository;
  private final ObjectStorage objectStorage;
  private final UserService userService;
  private final ApplicationEventPublisher events;
  private final TrackQueryService queryService;
  private final TransactionTemplate transaction;

  public TrackService(
      TrackRepository trackRepository,
      ObjectStorage objectStorage,
      UserService userService,
      ApplicationEventPublisher events,
      TrackQueryService queryService,
      TransactionTemplate transaction) {
    this.trackRepository = trackRepository;
    this.objectStorage = objectStorage;
    this.userService = userService;
    this.events = events;
    this.queryService = queryService;
    this.transaction = transaction;
  }

  /**
   * The track, if the caller owns it. A track the caller may not see yet answers as missing; one
   * they can see but do not own answers 403. The domain decides which ({@link
   * Track#requireOwnedBy}). For use inside a transaction, within this module.
   */
  TrackEntity requireOwned(Long trackId, Long callerId) {
    TrackEntity entity = load(trackId);
    TrackDomainMapper.toDomain(entity).requireOwnedBy(callerId);
    return entity;
  }

  /**
   * Changes the title and/or the featured artists and answers with the track as it now is, read in
   * the same transaction that wrote it.
   *
   * <p>Whether the featured users exist may need a call to auth_service, so it is asked with no
   * transaction open. That makes three steps: check what can be checked and authorize (first, so a
   * stranger learns nothing); ask about the users; then, in a new transaction, authorize again
   * (the track may have changed hands meanwhile) and apply.
   */
  public TrackResponse updateTrack(Long trackId, Long callerId, PatchTrackRequest patch) {
    Check check = transaction.execute(status -> check(trackId, callerId, patch));
    Set<Long> known =
        check.toResolve().isEmpty()
            ? Set.of()
            : userService.resolveKnown(new ArrayList<>(check.toResolve()));
    return transaction.execute(status -> apply(trackId, callerId, patch, check, known));
  }

  /** What step one found: the problems so far, and the users that still have to be looked up. */
  private record Check(List<Issue> issues, List<Long> toResolve) {}

  private Check check(Long trackId, Long callerId, PatchTrackRequest patch) {
    Track track = TrackDomainMapper.toDomain(requireOwned(trackId, callerId));

    // Every problem is reported together: the domain's own checks first, then (in apply) the one
    // the domain cannot make: do these users exist?
    List<Issue> issues = new ArrayList<>();
    if (patch.hasTitle()) issues.addAll(Track.titleIssues(patch.title()));
    List<Long> toResolve = List.of();
    if (patch.hasFeaturedArtistIds()) {
      List<Issue> structural =
          Track.featuredArtistIssues(patch.featuredArtistIds(), track.ownerId());
      issues.addAll(structural);
      if (structural.isEmpty()) {
        toResolve = List.copyOf(new LinkedHashSet<>(patch.featuredArtistIds()));
      }
    }
    if (!patch.hasTitle() && !patch.hasFeaturedArtistIds()) {
      issues.add(new Issue("body", "title or featuredArtistIds is required"));
    }
    return new Check(issues, toResolve);
  }

  private TrackResponse apply(
      Long trackId, Long callerId, PatchTrackRequest patch, Check check, Set<Long> known) {
    TrackEntity entity = requireOwned(trackId, callerId);
    Track track = TrackDomainMapper.toDomain(entity);

    List<Issue> issues = new ArrayList<>(check.issues());
    List<Long> unknown = check.toResolve().stream().filter(id -> !known.contains(id)).toList();
    if (!unknown.isEmpty()) issues.add(new Issue("featuredArtistIds", "unknown user ids: " + unknown));
    if (!issues.isEmpty()) throw new InvalidInputException(issues);

    if (patch.hasTitle()) track.rename(patch.title());
    if (patch.hasFeaturedArtistIds()) {
      track.replaceFeaturedArtists(check.toResolve());
      List<Long> everyone = new ArrayList<>();
      everyone.add(track.ownerId());
      everyone.addAll(track.featuredArtistIds());
      replaceArtistRows(entity, everyone, track.ownerId());
    }
    TrackDomainMapper.writeBack(track, entity);
    return queryService.toResponse(entity, callerId);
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

  private void replaceArtistRows(TrackEntity track, List<Long> userIds, Long ownerId) {
    track.getFeatures().clear();
    trackRepository.flush(); // gotta force this or it will raise NonUniqueObjectException

    track
        .getFeatures()
        .addAll(
            userIds.stream()
                .map(userId ->
                    TrackUserEntity.of(
                        track,
                        userId,
                        Objects.equals(userId, ownerId) ? TrackRole.OWNER : TrackRole.FEATURE))
                .toList());
  }

  private TrackEntity load(Long trackId) {
    return trackRepository
        .findByIdWithFeatures(trackId)
        .orElseThrow(
            () -> new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found."));
  }
}
