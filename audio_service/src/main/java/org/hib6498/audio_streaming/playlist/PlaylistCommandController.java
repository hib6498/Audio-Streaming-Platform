package org.hib6498.audio_streaming.playlist;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.hib6498.audio_streaming.playlist.dtos.CreatePlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PatchPlaylistRequest;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.user.UserInfoEntity;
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
  private final UserService userService;
  private final PlaylistResponseMapper mapper;

  public PlaylistCommandController(
      PlaylistService playlistService, UserService userService, PlaylistResponseMapper mapper) {
    this.playlistService = playlistService;
    this.userService = userService;
    this.mapper = mapper;
  }

  @PostMapping
  public ResponseEntity<PlaylistResponse> create(
      @RequestBody CreatePlaylistRequest request,
      @AuthenticationPrincipal UserInfoEntity principal,
      HttpServletRequest http) {
    // Resolved before the service opens its transaction: this may call the auth service.
    UserInfoEntity owner = userService.populateUserInfoObject(principal);
    PlaylistEntity created = playlistService.create(owner, request);
    URI location = URI.create(http.getContextPath() + "/playlists/" + created.getPlaylistId());
    return ResponseEntity.created(location).body(mapper.toResponse(created));
  }

  @PatchMapping("/{playlistId}")
  public PlaylistResponse update(
      @PathVariable Long playlistId,
      @RequestBody PatchPlaylistRequest patch,
      @AuthenticationPrincipal UserInfoEntity principal) {
    return mapper.toResponse(playlistService.update(playlistId, principal.getUserId(), patch));
  }

  @DeleteMapping("/{playlistId}")
  public ResponseEntity<Void> delete(
      @PathVariable Long playlistId, @AuthenticationPrincipal UserInfoEntity principal) {
    playlistService.delete(playlistId, principal.getUserId());
    return ResponseEntity.noContent().build();
  }

  @PutMapping("/{playlistId}/tracks/{trackId}")
  public ResponseEntity<Void> addTrack(
      @PathVariable Long playlistId,
      @PathVariable Long trackId,
      @AuthenticationPrincipal UserInfoEntity principal) {
    playlistService.addTrack(playlistId, trackId, principal.getUserId());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/{playlistId}/tracks/{trackId}")
  public ResponseEntity<Void> removeTrack(
      @PathVariable Long playlistId,
      @PathVariable Long trackId,
      @AuthenticationPrincipal UserInfoEntity principal) {
    playlistService.removeTrack(playlistId, trackId, principal.getUserId());
    return ResponseEntity.noContent().build();
  }
}
