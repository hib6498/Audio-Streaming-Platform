package org.hib6498.audio_streaming.playlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.playlist.dtos.PlaylistResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.junit.jupiter.api.Test;

class PlaylistResponseMapperTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");

  private static final UserRef ADA = new UserRef(7L, "Ada", "/api/v1/users/7/avatar");

  private final PlaylistResponseMapper mapper = new PlaylistResponseMapper(new ApiPaths("/api/v1"));

  private static PlaylistEntity playlist() {
    return new PlaylistEntity()
        .setPlaylistId(5L)
        .setTitle("Road trip")
        .setDescription("Long drives")
        .setCreatedAt(Timestamp.from(CREATED))
        .setOwnerId(7L);
  }

  @Test
  void every_field_of_the_contracts_playlist_is_filled() {
    PlaylistResponse response = mapper.toResponse(playlist(), ADA);

    assertThat(response.playlistId()).isEqualTo(5L);
    assertThat(response.title()).isEqualTo("Road trip");
    assertThat(response.description()).isEqualTo("Long drives");
    assertThat(response.createdAt()).isEqualTo(CREATED);
    assertThat(response.artworkUrl()).isEqualTo("/api/v1/playlists/5/artwork");
    assertThat(response.owner().userId()).isEqualTo(7L);
    assertThat(response.owner().displayName()).isEqualTo("Ada");
    assertThat(response.owner().avatarUrl()).isEqualTo("/api/v1/users/7/avatar");
  }

  @Test
  void a_playlist_without_a_description_has_a_null_one() {
    assertThat(mapper.toResponse(playlist().setDescription(null), ADA).description()).isNull();
  }

  @Test
  void a_playlist_without_an_owner_is_a_bug_not_a_response() {
    assertThatThrownBy(() -> mapper.toResponse(playlist().setOwnerId(null), ADA))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> mapper.toResponse(playlist(), null))
        .isInstanceOf(IllegalStateException.class);
  }
}
