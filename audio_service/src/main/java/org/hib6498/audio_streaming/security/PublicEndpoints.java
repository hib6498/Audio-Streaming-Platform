package org.hib6498.audio_streaming.security;

import java.util.List;

/** The endpoints that work without a login. GET only. */
public final class PublicEndpoints {
  private PublicEndpoints() {}

  private static final List<String> GET_PATTERNS =
      List.of(
          "/tracks",
          "/tracks/*",
          "/tracks/*/stream-url",
          "/tracks/*/artwork",
          "/artists",
          // Listed one by one: a wildcard would also open /search/users, which returns usernames.
          "/search/suggest",
          "/search/tracks",
          "/search/artists",
          "/users/*/tracks",
          "/users/*/playlists",
          "/playlists",
          "/playlists/*",
          "/playlists/*/tracks",
          "/playlists/*/artwork");

  public static String[] getPatterns() {
    return GET_PATTERNS.toArray(String[]::new);
  }
}
