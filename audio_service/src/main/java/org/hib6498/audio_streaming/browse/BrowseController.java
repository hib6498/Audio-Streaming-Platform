package org.hib6498.audio_streaming.browse;

import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public pages about artists and users, and the tracks of a playlist. All of them are GETs. */
@RestController
public class BrowseController {
  private final BrowseService browseService;

  public BrowseController(BrowseService browseService) {
    this.browseService = browseService;
  }

  @GetMapping("/artists")
  public PageResponse<UserRef> artists(
      @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
    return browseService.artists(PageParams.of(page, size));
  }

  @GetMapping("/users/{userId}/tracks")
  public PageResponse<TrackResponse> tracks(
      @PathVariable Long userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    return browseService.tracksOf(userId, PageParams.of(page, size));
  }

  @GetMapping("/users/{userId}/playlists")
  public PageResponse<PlaylistResponse> playlists(
      @PathVariable Long userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    return browseService.playlistsOf(userId, PageParams.of(page, size));
  }

  @GetMapping("/playlists/{playlistId}/tracks")
  public PageResponse<TrackResponse> playlistTracks(
      @PathVariable Long playlistId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    return browseService.playlistTracks(playlistId, PageParams.of(page, size));
  }
}
