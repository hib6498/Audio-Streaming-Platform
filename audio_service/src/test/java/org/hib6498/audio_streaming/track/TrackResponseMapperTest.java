package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.hib6498.audio_streaming.api.ApiPaths;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.junit.jupiter.api.Test;

/** Entities are never passed to assertThat: their Lombok toString() is circular. */
class TrackResponseMapperTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T10:15:30Z");

  private static final Map<Long, UserRef> USERS =
      Map.of(
          7L, new UserRef(7L, "Ada", "/api/v1/users/7/avatar"),
          9L, new UserRef(9L, "Bo", "/api/v1/users/9/avatar"),
          12L, new UserRef(12L, "Cy", "/api/v1/users/12/avatar"));

  private final TrackResponseMapper mapper = new TrackResponseMapper(new ApiPaths("/api/v1"));

  @Test
  void the_owner_and_the_featured_artists_are_told_apart_and_the_owner_is_never_featured() {
    TrackEntity track = track(TrackStatus.READY);
    List<TrackUserEntity> features =
        List.of(
            feature(user(12, "Cy"), TrackRole.FEATURE),
            feature(user(7, "Ada"), TrackRole.OWNER),
            feature(user(9, "Bo"), TrackRole.FEATURE));

    TrackResponse response = mapper.toResponse(track, features, USERS, null);

    assertThat(response.owner()).isEqualTo(new UserRef(7L, "Ada", "/api/v1/users/7/avatar"));
    assertThat(response.featuredArtists())
        .containsExactly(
            new UserRef(9L, "Bo", "/api/v1/users/9/avatar"),
            new UserRef(12L, "Cy", "/api/v1/users/12/avatar"));
  }

  @Test
  void the_basic_fields_come_through_with_server_relative_urls() {
    TrackResponse response =
        mapper.toResponse(
            track(TrackStatus.READY),
            List.of(feature(user(7, "Ada"), TrackRole.OWNER)),
            USERS,
            null);

    assertThat(response.trackId()).isEqualTo(42L);
    assertThat(response.title()).isEqualTo("Night Drive");
    assertThat(response.status()).isEqualTo(TrackStatus.READY);
    assertThat(response.createdAt()).isEqualTo(CREATED);
    assertThat(response.artworkUrl()).isEqualTo("/api/v1/tracks/42/artwork");
    assertThat(response.featuredArtists()).isEmpty();
    assertThat(response.failureReason()).isNull();
  }

  @Test
  void a_failed_track_shows_its_reason_to_the_owner_only() {
    TrackEntity track = track(TrackStatus.FAILED).setFailureReason("ffmpeg exited with 1");
    List<TrackUserEntity> features = List.of(feature(user(7, "Ada"), TrackRole.OWNER));

    assertThat(mapper.toResponse(track, features, USERS, 7L).failureReason())
        .isEqualTo("ffmpeg exited with 1");
    assertThat(mapper.toResponse(track, features, USERS, 8L).failureReason()).isNull();
    assertThat(mapper.toResponse(track, features, USERS, null).failureReason()).isNull();
  }

  @Test
  void the_reason_is_only_shown_for_a_track_that_is_failed() {
    TrackEntity track = track(TrackStatus.ENCODING).setFailureReason("left over from a retry");

    TrackResponse response =
        mapper.toResponse(track, List.of(feature(user(7, "Ada"), TrackRole.OWNER)), USERS, 7L);

    assertThat(response.failureReason()).isNull();
  }

  @Test
  void a_very_long_reason_is_cut_to_500_characters() {
    TrackEntity track = track(TrackStatus.FAILED).setFailureReason("x".repeat(900));

    TrackResponse response =
        mapper.toResponse(track, List.of(feature(user(7, "Ada"), TrackRole.OWNER)), USERS, 7L);

    assertThat(response.failureReason()).hasSize(500);
  }

  @Test
  void a_user_missing_from_the_lookup_is_an_internal_error() {
    TrackEntity track = track(TrackStatus.READY);
    List<TrackUserEntity> features = List.of(feature(user(7, "Ada"), TrackRole.OWNER));

    assertThatThrownBy(() -> mapper.toResponse(track, features, Map.of(), null))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void a_track_without_an_owner_is_an_internal_error() {
    TrackEntity track = track(TrackStatus.READY);
    List<TrackUserEntity> onlyFeatured = List.of(feature(user(9, "Bo"), TrackRole.FEATURE));

    assertThatThrownBy(() -> mapper.toResponse(track, onlyFeatured, USERS, null))
        .isInstanceOf(IllegalStateException.class);
  }

  private static TrackEntity track(TrackStatus status) {
    return new TrackEntity()
        .setTrackId(42L)
        .setTitle("Night Drive")
        .setTrackStatus(status)
        .setCreatedAt(Timestamp.from(CREATED));
  }

  private static UserRef user(long id, String name) {
    return USERS.get(id);
  }

  private static TrackUserEntity feature(UserRef user, TrackRole role) {
    return TrackUserEntity.of(track(TrackStatus.READY), user.userId(), role);
  }
}
