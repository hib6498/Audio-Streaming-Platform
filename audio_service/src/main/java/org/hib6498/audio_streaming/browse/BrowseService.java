package org.hib6498.audio_streaming.browse;

import java.util.Map;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.playlist.PlaylistQueryService;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.TrackQueryService;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public pages that stitch several modules together: who the artists are, what one user made,
 * and the tracks of a playlist. It depends on the modules; none of them depends on it.
 */
@Service
@Transactional(readOnly = true)
public class BrowseService {
  private final BrowseQueries queries;
  private final UserService userService;
  private final TrackQueryService trackQueryService;
  private final PlaylistQueryService playlistQueryService;

  public BrowseService(
      BrowseQueries queries,
      UserService userService,
      TrackQueryService trackQueryService,
      PlaylistQueryService playlistQueryService) {
    this.queries = queries;
    this.userService = userService;
    this.trackQueryService = trackQueryService;
    this.playlistQueryService = playlistQueryService;
  }

  public PageResponse<UserRef> artists(PageParams params) {
    Page<Long> ids = queries.artistIds(params.toPageable(Sort.unsorted()));
    Map<Long, UserRef> refs = userService.refs(ids.getContent());
    return PageResponse.from(ids, refs::get);
  }

  public PageResponse<TrackResponse> tracksOf(Long userId, PageParams params) {
    userService.requireExists(userId);
    return trackQueryService.listByArtist(userId, params);
  }

  public PageResponse<PlaylistResponse> playlistsOf(Long userId, PageParams params) {
    userService.requireExists(userId);
    return playlistQueryService.listOfUser(userId, params);
  }

  /** The playlist's READY tracks in the order they were added. */
  public PageResponse<TrackResponse> playlistTracks(Long playlistId, PageParams params) {
    playlistQueryService.requireExists(playlistId);
    // The query orders itself (oldest entry first), so the page must not add a sort of its own.
    Page<Long> ids =
        queries.readyTrackIdsOfPlaylist(playlistId, params.toPageable(Sort.unsorted()));
    return trackQueryService.byIds(ids, null);
  }
}
