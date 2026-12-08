package org.hib6498.audio_streaming.track;

import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/tracks")
public class TrackCommandController {
  private final TrackService trackService;
  private final TrackArtworkService artworkService;
  private final TrackQueryService queryService;

  public TrackCommandController(
      TrackService trackService,
      TrackArtworkService artworkService,
      TrackQueryService queryService) {
    this.trackService = trackService;
    this.artworkService = artworkService;
    this.queryService = queryService;
  }

  @PatchMapping("/{trackId}")
  public TrackResponse update(
      @PathVariable Long trackId,
      @RequestBody PatchTrackRequest patch,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    TrackEntity track = trackService.updateTrack(trackId, principal.userId(), patch);
    return queryService.toResponse(track, principal.userId());
  }

  @PutMapping(path = "/{trackId}/artwork", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Void> replaceArtwork(
      @PathVariable Long trackId,
      @RequestPart(value = "file", required = false) MultipartFile file,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    artworkService.replace(trackId, principal.userId(), file);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{trackId}/artwork")
  public ResponseEntity<Resource> artwork(
      @PathVariable Long trackId, @AuthenticationPrincipal AuthenticatedUser principal) {
    TrackArtworkService.Artwork artwork =
        artworkService.get(trackId, principal == null ? null : principal.userId());
    return ResponseEntity.ok().contentType(artwork.contentType()).body(artwork.resource());
  }

  @DeleteMapping("/{trackId}")
  public ResponseEntity<Void> delete(
      @PathVariable Long trackId, @AuthenticationPrincipal AuthenticatedUser principal) {
    trackService.deleteTrack(trackId, principal.userId());
    return ResponseEntity.noContent().build();
  }
}
