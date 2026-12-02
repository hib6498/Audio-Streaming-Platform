package org.hib6498.audio_streaming.security;

import java.util.List;

/** The endpoints that work without a login (API contract, section 2). GET only. */
public final class PublicEndpoints {
  private PublicEndpoints() {}

  private static final List<String> GET_PATTERNS =
      List.of(
          "/api/v1/tracks",
          "/api/v1/tracks/*",
          "/api/v1/tracks/*/stream-url",
          "/api/v1/tracks/*/artwork",
          "/api/v1/artists",
          "/api/v1/users/*/tracks",
          "/api/v1/users/*/playlists",
          "/api/v1/playlists",
          "/api/v1/playlists/*",
          "/api/v1/playlists/*/tracks",
          "/api/v1/playlists/*/artwork");

  public static String[] getPatterns() {
    return GET_PATTERNS.toArray(String[]::new);
  }
}
