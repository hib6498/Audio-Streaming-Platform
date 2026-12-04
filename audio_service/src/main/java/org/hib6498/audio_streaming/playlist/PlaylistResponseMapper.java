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

  public PlaylistResponse toResponse(PlaylistEntity playlist) {
    if (playlist.getUserInfo() == null) {
      throw new IllegalStateException("Playlist " + playlist.getPlaylistId() + " has no owner");
    }
    return new PlaylistResponse(
        playlist.getPlaylistId(),
        playlist.getTitle(),
        playlist.getDescription(),
        UserRef.from(playlist.getUserInfo(), paths),
        playlist.getCreatedAt().toInstant(),
        paths.playlistArtwork(playlist.getPlaylistId()));
  }
}
