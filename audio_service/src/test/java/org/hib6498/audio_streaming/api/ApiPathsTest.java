package org.hib6498.audio_streaming.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ApiPathsTest {

  @Test
  void the_artwork_path_follows_this_services_context_path() {
    assertThat(new ApiPaths("/api/v1").trackArtwork(42L)).isEqualTo("/api/v1/tracks/42/artwork");
    assertThat(new ApiPaths("").trackArtwork(42L)).isEqualTo("/tracks/42/artwork");
  }

  @Test
  void the_playlist_artwork_path_follows_this_services_context_path() {
    assertThat(new ApiPaths("/api/v1").playlistArtwork(5L))
        .isEqualTo("/api/v1/playlists/5/artwork");
    assertThat(new ApiPaths("").playlistArtwork(5L)).isEqualTo("/playlists/5/artwork");
  }

  @Test
  void the_avatar_path_points_at_the_auth_service_whatever_this_services_context_path_is() {
    assertThat(new ApiPaths("/api/v1").avatar(7L)).isEqualTo("/api/v1/users/7/avatar");
    assertThat(new ApiPaths("").avatar(7L)).isEqualTo("/api/v1/users/7/avatar");
  }
}
