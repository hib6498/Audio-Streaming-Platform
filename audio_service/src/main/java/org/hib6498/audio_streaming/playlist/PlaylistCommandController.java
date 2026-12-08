package org.hib6498.audio_streaming.playlist;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.security.AuthenticatedUser;
import org.hib6498.audio_streaming.user.UserRef;
import org.hib6498.audio_streaming.user.UserService;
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
  private final PlaylistQueryService queryService;
  private final UserService userService;
  private final PlaylistResponseMapper mapper;

  public PlaylistCommandController(
      PlaylistService playlistService,
      PlaylistQueryService queryService,
      UserService userService,
      PlaylistResponseMapper mapper) {
    this.playlistService = playlistService;
    this.queryService = queryService;
    this.userService = userService;
    this.mapper = mapper;
  }

  @PostMapping
  public ResponseEntity<PlaylistResponse> create(
      @RequestBody CreatePlaylistRequest request,
      @AuthenticationPrincipal AuthenticatedUser principal,
      HttpServletRequest http) {
    // Resolved before the service opens its transaction: this may call the auth service.
    UserRef owner = userService.ensureKnown(principal == null ? null : principal.userId());
    PlaylistEntity created = playlistService.create(owner.userId(), request);
    URI location = URI.create(http.getContextPath() + "/playlists/" + created.getPlaylistId());
    return ResponseEntity.created(location).body(mapper.toResponse(created, owner));
  }

  @PatchMapping("/{playlistId}")
  public PlaylistResponse update(
      @PathVariable Long playlistId,
      @RequestBody PatchPlaylistRequest patch,
      @AuthenticationPrincipal AuthenticatedUser principal) {
    return queryService.toResponse(playlistService.update(playlistId, principal.userId(), patch));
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
