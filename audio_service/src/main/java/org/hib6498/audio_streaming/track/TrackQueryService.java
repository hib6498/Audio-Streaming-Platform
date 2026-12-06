package org.hib6498.audio_streaming.track;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.SignedUrl;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.track.dtos.StreamUrlResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everything a caller may read about tracks, with the visibility rule applied in one place. */
@Service
@Transactional(readOnly = true)
public class TrackQueryService {
  /** How long a stream link works. */
  static final Duration STREAM_URL_VALIDITY = Duration.ofMinutes(20);

  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("trackId"));

  private final TrackRepository trackRepository;
  private final TrackUserRepository trackUserRepository;
  private final ObjectStorage objectStorage;
  private final TrackResponseMapper mapper;

  public TrackQueryService(
      TrackRepository trackRepository,
      TrackUserRepository trackUserRepository,
      ObjectStorage objectStorage,
      TrackResponseMapper mapper) {
    this.trackRepository = trackRepository;
    this.trackUserRepository = trackUserRepository;
    this.objectStorage = objectStorage;
    this.mapper = mapper;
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

  /** {@code callerId} is null for an anonymous caller. */
  public TrackResponse get(Long trackId, Long callerId) {
    TrackEntity track = findVisible(trackId, callerId);
    return mapper.toResponse(track, track.getFeatures(), callerId);
  }

  public StreamUrlResponse streamUrl(Long trackId, Long callerId) {
    TrackEntity track = findVisible(trackId, callerId);
    if (track.getTrackStatus() != TrackStatus.READY) {
      throw new ApiException(ErrorCode.TRACK_NOT_READY, ErrorCode.TRACK_NOT_READY.defaultDetail());
    }
    SignedUrl signed =
        objectStorage.createDownloadUrl(
            StorageKey.tracks(track.getStore().getS3Key()), STREAM_URL_VALIDITY);
    return new StreamUrlResponse(signed.url().toString(), signed.expiresAt());
  }

  public TrackEntity findVisible(Long trackId, Long callerId) {
    TrackEntity track =
        trackRepository.findByIdWithFeatures(trackId).orElseThrow(TrackQueryService::notFound);
    // Until it is READY a track answers exactly like a missing one for everyone but its owner.
    if (track.getTrackStatus() != TrackStatus.READY
        && !TrackOwners.isOwner(track.getFeatures(), callerId)) {
      throw notFound();
    }
    return track;
  }

  /** Turns a page of tracks into responses, loading the page's artists in one query. */
  public PageResponse<TrackResponse> toPage(Page<TrackEntity> page, Long callerId) {
    Map<Long, List<TrackUserEntity>> featuresByTrack = featuresOf(page.getContent());
    return PageResponse.from(
        page,
        track ->
            mapper.toResponse(
                track, featuresByTrack.getOrDefault(track.getTrackId(), List.of()), callerId));
  }

  /** One query for the whole page, instead of one per track. */
  private Map<Long, List<TrackUserEntity>> featuresOf(Collection<TrackEntity> tracks) {
    if (tracks.isEmpty()) return Map.of();
    List<Long> ids = tracks.stream().map(TrackEntity::getTrackId).toList();
    return trackUserRepository.findByTrackIds(ids).stream()
        .collect(Collectors.groupingBy(feature -> feature.getTrack().getTrackId()));
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "The track was not found.");
  }
}
