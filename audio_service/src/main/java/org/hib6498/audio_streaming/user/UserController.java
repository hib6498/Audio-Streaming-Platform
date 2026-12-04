package org.hib6498.audio_streaming.user;

import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public pages about artists and users. Profiles themselves belong to auth_service. */
@RestController
public class UserController {
  private final UserQueryService userQueryService;

  public UserController(UserQueryService userQueryService) {
    this.userQueryService = userQueryService;
  }

  @GetMapping("/artists")
  public PageResponse<UserRef> artists(
      @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
    return userQueryService.artists(PageParams.of(page, size));
  }

  @GetMapping("/users/{userId}/tracks")
  public PageResponse<TrackResponse> tracks(
      @PathVariable Long userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    return userQueryService.tracksOf(userId, PageParams.of(page, size));
  }

  @GetMapping("/users/{userId}/playlists")
  public PageResponse<PlaylistResponse> playlists(
      @PathVariable Long userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    return userQueryService.playlistsOf(userId, PageParams.of(page, size));
  }
}
