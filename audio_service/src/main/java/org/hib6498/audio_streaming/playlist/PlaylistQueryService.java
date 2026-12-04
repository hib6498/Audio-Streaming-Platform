package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everything anyone may read about playlists. Playlists are public, so nothing here is hidden. */
@Service
@Transactional(readOnly = true)
public class PlaylistQueryService {
  private static final Sort NEWEST_FIRST =
      Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("playlistId"));

  private final PlaylistRepository playlistRepository;
  private final PlaylistTrackRepository playlistTrackRepository;
  private final TrackQueryService trackQueryService;
  private final PlaylistResponseMapper mapper;

  public PlaylistQueryService(
      PlaylistRepository playlistRepository,
      PlaylistTrackRepository playlistTrackRepository,
      TrackQueryService trackQueryService,
      PlaylistResponseMapper mapper) {
    this.playlistRepository = playlistRepository;
    this.playlistTrackRepository = playlistTrackRepository;
    this.trackQueryService = trackQueryService;
    this.mapper = mapper;
  }

  public PageResponse<PlaylistResponse> list(PageParams params) {
    Page<PlaylistEntity> page = playlistRepository.findAll(params.toPageable(NEWEST_FIRST));
    return PageResponse.from(page, mapper::toResponse);
  }

  /** The caller is expected to have checked that the user exists. */
  public PageResponse<PlaylistResponse> listOfUser(Long userId, PageParams params) {
    Page<PlaylistEntity> page =
        playlistRepository.findByUserInfo_UserId(userId, params.toPageable(NEWEST_FIRST));
    return PageResponse.from(page, mapper::toResponse);
  }

  public PlaylistResponse get(Long playlistId) {
    return mapper.toResponse(find(playlistId));
  }

  /** The playlist's READY tracks in the order they were added. */
  public PageResponse<TrackResponse> tracks(Long playlistId, PageParams params) {
    if (!playlistRepository.existsById(playlistId)) throw notFound();
    // The query orders itself (oldest entry first), so the page must not add a sort of its own.
    Page<TrackEntity> page =
        playlistTrackRepository.findReadyTracks(playlistId, params.toPageable(Sort.unsorted()));
    return trackQueryService.toPage(page, null);
  }

  /** The one place that turns a missing playlist into PLAYLIST_NOT_FOUND. */
  public PlaylistEntity find(Long playlistId) {
    return playlistRepository.findById(playlistId).orElseThrow(PlaylistQueryService::notFound);
  }

  private static NotFoundException notFound() {
    return new NotFoundException(ErrorCode.PLAYLIST_NOT_FOUND, "The playlist was not found.");
  }
}
