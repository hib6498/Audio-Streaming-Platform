package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.api.PageParams;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestHeader;
import org.hib6498.audio_streaming.utils.ImageCaching;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The public side of playlists. */
@RestController
@RequestMapping("/playlists")
public class PlaylistQueryController {
  private final PlaylistQueryService queryService;
  private final PlaylistArtworkService artworkService;

  public PlaylistQueryController(
      PlaylistQueryService queryService, PlaylistArtworkService artworkService) {
    this.queryService = queryService;
    this.artworkService = artworkService;
  }

  @GetMapping
  public PageResponse<PlaylistResponse> list(
      @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
    return queryService.list(PageParams.of(page, size));
  }

  @GetMapping("/{playlistId}")
  public PlaylistResponse get(@PathVariable Long playlistId) {
    return queryService.get(playlistId);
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
