package org.hib6498.audio_streaming.browse;

import java.time.Duration;
import java.util.Set;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;

/** Public pages about artists and users, and the tracks of a playlist. All of them are GETs. */
@RestController
public class BrowseController {
  private static final Duration TTL = Duration.ofSeconds(60);

  private final BrowseService browseService;
  private final ResponseCache cache;

  public BrowseController(BrowseService browseService, ResponseCache cache) {
    this.browseService = browseService;
    this.cache = cache;
  }

  @GetMapping("/artists")
  public PageResponse<UserRef> artists(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "artists",
        "",
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.TRACKS),
        new TypeReference<PageResponse<UserRef>>() {},
        () -> browseService.artists(params));
  }

  @GetMapping("/users/{userId}/tracks")
  public PageResponse<TrackResponse> tracks(
      @PathVariable Long userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "user-tracks",
        String.valueOf(userId),
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.TRACKS),
        new TypeReference<PageResponse<TrackResponse>>() {},
        () -> browseService.tracksOf(userId, params));
  }

  @GetMapping("/users/{userId}/playlists")
  public PageResponse<PlaylistResponse> playlists(
      @PathVariable Long userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "user-playlists",
        String.valueOf(userId),
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.PLAYLISTS),
        new TypeReference<PageResponse<PlaylistResponse>>() {},
        () -> browseService.playlistsOf(userId, params));
  }

  @GetMapping("/playlists/{playlistId}/tracks")
  public PageResponse<TrackResponse> playlistTracks(
      @PathVariable Long playlistId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size) {
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "playlist-tracks",
        String.valueOf(playlistId),
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.TRACKS, Generation.PLAYLISTS),
        new TypeReference<PageResponse<TrackResponse>>() {},
        () -> browseService.playlistTracks(playlistId, params));
  }
}
