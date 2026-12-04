package org.hib6498.audio_streaming.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Builds the server-relative paths that responses hand to clients. */
@Component
public class ApiPaths {
  // Avatars are served by auth_service, which has its own prefix.
  private static final String AUTH_SERVICE_PREFIX = "/api/v1";

  private final String contextPath;

  public ApiPaths(@Value("${server.servlet.context-path:}") String contextPath) {
    this.contextPath = contextPath;
  }

  public String trackArtwork(Long trackId) {
    return contextPath + "/tracks/" + trackId + "/artwork";
  }

  public String playlistArtwork(Long playlistId) {
    return contextPath + "/playlists/" + playlistId + "/artwork";
  }

  public String avatar(Long userId) {
    return AUTH_SERVICE_PREFIX + "/users/" + userId + "/avatar";
  }
}
