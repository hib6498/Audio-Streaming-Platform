package org.hib6498.audio_streaming.playlist;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Everything here needs a login; the security config denies the rest by default. */
@RestController
@RequestMapping("/playlists")
public class PlaylistCommandController {
  private final PlaylistService playlistService;

  public PlaylistCommandController(PlaylistService playlistService) {
    this.playlistService = playlistService;
  }

  @PostMapping
  public ResponseEntity<PlaylistResponse> create(
      @RequestBody CreatePlaylistRequest request,
      @AuthenticationPrincipal AuthenticatedUser principal,
      HttpServletRequest http) {
    PlaylistResponse created =
        playlistService.create(principal == null ? null : principal.userId(), request);
    URI location = URI.create(http.getContextPath() + "/playlists/" + created.playlistId());
    return ResponseEntity.created(location).body(created);
  }

  @PatchMapping("/{playlistId}")
  public PlaylistResponse update(
      @PathVariable Long playlistId,
      @RequestBody PatchPlaylistRequest patch,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    return playlistService.update(playlistId, principal.userId(), patch);
  }

  @DeleteMapping("/{playlistId}")
  public ResponseEntity<Void> delete(
      @PathVariable Long playlistId, @AuthenticationPrincipal AuthenticatedUser principal) {
    playlistService.delete(playlistId, principal.userId());
    return ResponseEntity.noContent().build();
  }

  @PutMapping("/{playlistId}/tracks/{trackId}")
  public ResponseEntity<Void> addTrack(
      @PathVariable Long playlistId,
      @PathVariable Long trackId,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    playlistService.addTrack(playlistId, trackId, principal.userId());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/{playlistId}/tracks/{trackId}")
  public ResponseEntity<Void> removeTrack(
      @PathVariable Long playlistId,
      @PathVariable Long trackId,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    playlistService.removeTrack(playlistId, trackId, principal.userId());
    return ResponseEntity.noContent().build();
  }
}
