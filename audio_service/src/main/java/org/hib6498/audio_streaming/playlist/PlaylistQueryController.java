package org.hib6498.audio_streaming.playlist;

import java.time.Duration;
import java.util.Set;
import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.utils.ImageCaching;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;

/** The public side of playlists. */
@RestController
@RequestMapping("/playlists")
public class PlaylistQueryController {
  private static final Duration TTL = Duration.ofSeconds(60);

  private final PlaylistQueryService queryService;
  private final PlaylistArtworkService artworkService;
  private final ResponseCache cache;

  public PlaylistQueryController(
      PlaylistQueryService queryService,
      PlaylistArtworkService artworkService,
      ResponseCache cache) {
    this.cache = cache;
    this.queryService = queryService;
    this.artworkService = artworkService;
  }

  @GetMapping
  public PageResponse<PlaylistResponse> list(
      @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
    PageParams params = PageParams.of(page, size);
    return cache.getPage(
        "playlists",
        "",
        params.page(),
        params.size(),
        TTL,
        Set.of(Generation.PLAYLISTS),
        new TypeReference<PageResponse<PlaylistResponse>>() {},
        () -> queryService.list(params));
  }

  @GetMapping("/{playlistId}")
  public PlaylistResponse get(@PathVariable Long playlistId) {
    return cache.get(
        "playlist",
        String.valueOf(playlistId),
        TTL,
        Set.of(Generation.PLAYLISTS),
        new TypeReference<PlaylistResponse>() {},
        () -> queryService.get(playlistId));
  }

  @GetMapping("/{playlistId}/artwork")
  public ResponseEntity<Resource> artwork(
      @PathVariable Long playlistId, @RequestHeader HttpHeaders requestHeaders) {
    PlaylistArtworkService.Artwork artwork = artworkService.get(playlistId); // 404 if unknown
    if (ImageCaching.notModified(requestHeaders, PlaylistArtworkService.ETAG)) {
      return ImageCaching.notModifiedResponse(PlaylistArtworkService.ETAG, true);
    }
    return ImageCaching.ok(
        PlaylistArtworkService.ETAG,
        true,
        new ImageCaching.Served(artwork.resource(), artwork.contentType()));
  }
}
