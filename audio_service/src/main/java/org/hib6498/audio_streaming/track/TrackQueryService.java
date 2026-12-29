package org.hib6498.audio_streaming.track;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.SignedUrl;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.track.domain.Track;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.StreamUrlResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everything a caller may read about tracks, with the visibility rule applied in one place. */
@Service
@Transactional(readOnly = true)
public class TrackQueryService {
  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("trackId"));

  private final TrackRepository trackRepository;
  private final TrackUserRepository trackUserRepository;
  private final ObjectStorage objectStorage;
  private final TrackResponseMapper mapper;
  private final UserService userService;
  private final Duration streamLinkValidity;

  public TrackQueryService(
      TrackRepository trackRepository,
      TrackUserRepository trackUserRepository,
      ObjectStorage objectStorage,
      TrackResponseMapper mapper,
      UserService userService,
      @Value("${tracks.stream-link-validity:20m}") Duration streamLinkValidity) {
    if (streamLinkValidity.isNegative()
        || streamLinkValidity.isZero()
        || streamLinkValidity.compareTo(Duration.ofDays(7)) > 0) {
      throw new IllegalArgumentException(
          "tracks.stream-link-validity must be above zero and at most 7 days, but is "
              + streamLinkValidity);
    }
    this.streamLinkValidity = streamLinkValidity;
    this.trackRepository = trackRepository;
    this.trackUserRepository = trackUserRepository;
    this.objectStorage = objectStorage;
    this.mapper = mapper;
    this.userService = userService;
  }

  public PageResponse<TrackResponse> listReady(PageParams params) {
    Page<TrackEntity> page =
        trackRepository.findByTrackStatus(TrackStatus.READY, params.toPageable(NEWEST_FIRST));
    return toPage(page, null);
  }

  /** Ready tracks the user made or is featured on, newest first. */
  public PageResponse<TrackResponse> listByArtist(Long userId, PageParams params) {
    Page<TrackEntity> page =
        trackRepository.findByArtistWithStatus(
            userId, TrackStatus.READY, params.toPageable(NEWEST_FIRST));
    return toPage(page, null);
  }

  /** The caller's own tracks in every status, optionally narrowed to one. */
  public PageResponse<TrackResponse> listOwn(Long callerId, TrackStatus status, PageParams params) {
    Pageable pageable = params.toPageable(NEWEST_FIRST);
    Page<TrackEntity> page =
        status == null
            ? trackRepository.findOwnedBy(callerId, pageable)
            : trackRepository.findOwnedByWithStatus(callerId, status, pageable);
    return toPage(page, callerId);
  }

  /**
   * A page of tracks that another module has already selected and ordered, by id. The page keeps
   * its order, its numbers and its total; an id with no track (deleted meanwhile) is skipped.
   */
  public PageResponse<TrackResponse> byIds(Page<Long> ids, Long callerId) {
    Map<Long, TrackEntity> found =
        trackRepository.findAllById(ids.getContent()).stream()
            .collect(Collectors.toMap(TrackEntity::getTrackId, Function.identity()));
    List<TrackEntity> tracks =
        ids.getContent().stream().map(found::get).filter(Objects::nonNull).toList();
    Map<Long, TrackResponse> responses = respond(tracks, callerId);
    return new PageResponse<>(
        tracks.stream().map(track -> responses.get(track.getTrackId())).toList(),
        ids.getNumber(),
        ids.getSize(),
        ids.getTotalElements(),
        ids.getTotalPages());
  }

  /** {@code callerId} is null for an anonymous caller. */
  public TrackResponse get(Long trackId, Long callerId) {
    return toResponse(findVisible(trackId, callerId), callerId);
  }

  /** One track as a response, with its artists looked up in the user module. */
  TrackResponse toResponse(TrackEntity track, Long callerId) {
    List<TrackUserEntity> features = track.getFeatures();
    Map<Long, UserRef> users = userService.refs(TrackDomainMapper.userIds(features));
    return mapper.toResponse(track, features, users, callerId);
  }

  public StreamUrlResponse streamUrl(Long trackId, Long callerId) {
    Track track = TrackDomainMapper.toDomain(findVisible(trackId, callerId));
    track.requireReady();
    if (track.streamKey() == null) {
      throw new IllegalStateException("Track " + trackId + " is READY but has no stream key");
    }
    SignedUrl signed =
        objectStorage.createDownloadUrl(StorageKey.tracks(track.streamKey()), streamLinkValidity);
    return new StreamUrlResponse(signed.url().toString(), signed.expiresAt());
  }

  /**
   * For other modules that need a track this caller may use for something that needs it playable
   * (adding it to a playlist): throws if it is missing or hidden from the caller (404), or not
   * READY (409). They are not handed the track itself.
   */
  public void requireReadyFor(Long trackId, Long callerId) {
    TrackDomainMapper.toDomain(findVisible(trackId, callerId)).requireReady();
  }

  /** Where a track's artwork is stored. {@code key} is null when the track has none. */
  record ArtworkRef(String key, String contentType, boolean publicToAll) {}

  /**
   * Which stored file is this track's artwork, if the caller may see the track. Only the database
   * is read, so the caller can fetch the file afterwards with no transaction open.
   */
  ArtworkRef artworkOf(Long trackId, Long callerId) {
    TrackEntity track = findVisible(trackId, callerId);
    // a track is visible to everyone only once it is published (READY); before that, to its artists
    return new ArtworkRef(
        track.getCoverArtKey(),
        track.getCoverArtContentType(),
        track.getTrackStatus() == TrackStatus.READY);
  }

  /** The track, if this caller may see it: missing and hidden answer the same way. */
  TrackEntity findVisible(Long trackId, Long callerId) {
    TrackEntity entity =
        trackRepository.findByIdWithFeatures(trackId).orElseThrow(TrackQueryService::notFound);
    TrackDomainMapper.toDomain(entity).requireVisibleTo(callerId);
    return entity;
  }

  /** Turns a page of tracks into responses, loading the page's artists in two queries in all. */
  private PageResponse<TrackResponse> toPage(Page<TrackEntity> page, Long callerId) {
    Map<Long, TrackResponse> responses = respond(page.getContent(), callerId);
    return PageResponse.from(page, track -> responses.get(track.getTrackId()));
  }

  private Map<Long, TrackResponse> respond(List<TrackEntity> tracks, Long callerId) {
    Map<Long, List<TrackUserEntity>> featuresByTrack = featuresOf(tracks);
    Set<Long> userIds = new HashSet<>();
    featuresByTrack
        .values()
        .forEach(features -> userIds.addAll(TrackDomainMapper.userIds(features)));
    Map<Long, UserRef> users = userService.refs(userIds);

    Map<Long, TrackResponse> responses = new HashMap<>();
    for (TrackEntity track : tracks) {
      List<TrackUserEntity> features = featuresByTrack.getOrDefault(track.getTrackId(), List.of());
      responses.put(track.getTrackId(), mapper.toResponse(track, features, users, callerId));
    }
    return responses;
  }

  /** One query for the whole page, instead of one per track. */
  private Map<Long, List<TrackUserEntity>> featuresOf(Collection<TrackEntity> tracks) {
    if (tracks.isEmpty()) return Map.of();
    List<Long> ids = tracks.stream().map(TrackEntity::getTrackId).toList();
    return trackUserRepository.findByTrackIds(ids).stream()
        .collect(Collectors.groupingBy(feature -> feature.getKey().getTrackId()));
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found.");
  }

  /**
   * The published ones among {@code ids}, in the order asked. Others are left out, not reported:
   * anyone may call this, so it must not say which unpublished ids exist.
   */
  public List<TrackResponse> readyByIds(List<Long> ids, Long callerId) {
    List<TrackEntity> ready =
        trackRepository.findAllById(ids).stream()
            .filter(track -> track.getTrackStatus() == TrackStatus.READY)
            .toList();
    Map<Long, TrackResponse> responses = respond(ready, callerId);
    return ids.stream().distinct().map(responses::get).filter(Objects::nonNull).toList();
  }

  /** Published track ids above {@code after}, ascending, so a caller can walk all of them. */
  public List<Long> readyIdsAfter(long after, int limit) {
    return trackRepository.findIdsAfter(TrackStatus.READY, after, Limit.of(limit));
  }
}
