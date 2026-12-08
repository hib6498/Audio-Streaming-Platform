package org.hib6498.audio_streaming.playlist;

import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.springframework.stereotype.Component;

@Component
public class PlaylistResponseMapper {
  private final ApiPaths paths;

  public PlaylistResponseMapper(ApiPaths paths) {
    this.paths = paths;
  }

  /** {@code owner} is how to show the playlist's owner, looked up in the user module. */
  public PlaylistResponse toResponse(PlaylistEntity playlist, UserRef owner) {
    if (playlist.getOwnerId() == null || owner == null) {
      throw new IllegalStateException("Playlist " + playlist.getPlaylistId() + " has no owner");
    }
    return new PlaylistResponse(
        playlist.getPlaylistId(),
        playlist.getTitle(),
        playlist.getDescription(),
        owner,
        playlist.getCreatedAt().toInstant(),
        paths.playlistArtwork(playlist.getPlaylistId()));
  }
}
