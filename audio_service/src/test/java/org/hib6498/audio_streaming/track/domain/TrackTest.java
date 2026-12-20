package org.hib6498.audio_streaming.track.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.junit.jupiter.api.Test;

/** The rules of a track, with no Spring, no database and no mocks. */
class TrackTest {

  private static final long OWNER = 7L;
  private static final long OTHER = 8L;

  private static Track track(TrackStatus status) {
    return Track.rehydrate(10L, "Night Drive", status, null, null, OWNER, List.of());
  }

  private static Track ready() {
    return Track.rehydrate(
        10L, "t", TrackStatus.READY, "tracks/10/audio.ogg", null, OWNER, List.of());
  }

  // ---------------------------------------------------------------- a new track

  @Test
  void a_new_track_is_a_draft_owned_by_its_creator_with_a_trimmed_title() {
    Track track = Track.draft("  Night Drive  ", OWNER);

    assertThat(track.status()).isEqualTo(TrackStatus.DRAFT);
    assertThat(track.title()).isEqualTo("Night Drive");
    assertThat(track.ownerId()).isEqualTo(OWNER);
    assertThat(track.featuredArtistIds()).isEmpty();
    assertThat(track.streamKey()).isNull();
  }

  @Test
  void a_new_track_needs_a_valid_title() {
    assertThatThrownBy(() -> Track.draft("   ", OWNER)).isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> Track.draft(null, OWNER)).isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> Track.draft("x".repeat(256), OWNER))
        .isInstanceOf(InvalidInputException.class);
    assertThat(Track.draft("x".repeat(255), OWNER).title()).hasSize(255);
  }

  @Test
  void a_stored_track_without_an_owner_is_a_data_error() {
    assertThatThrownBy(
            () -> Track.rehydrate(10L, "t", TrackStatus.READY, "k", null, null, List.of()))
        .isInstanceOf(IllegalStateException.class);
  }

  // ---------------------------------------------------------------- who may see it

  @Test
  void the_owner_sees_a_track_in_every_status() {
    for (TrackStatus status : TrackStatus.values()) {
      assertThat(track(status).isVisibleTo(OWNER)).as(status.name()).isTrue();
    }
  }

  @Test
  void everyone_else_including_anonymous_sees_only_a_ready_track() {
    for (TrackStatus status : TrackStatus.values()) {
      boolean visible = status == TrackStatus.READY;
      assertThat(track(status).isVisibleTo(OTHER)).as(status.name()).isEqualTo(visible);
      assertThat(track(status).isVisibleTo(null)).as(status.name()).isEqualTo(visible);
    }
  }

  @Test
  void a_hidden_track_answers_as_missing() {
    assertThatThrownBy(() -> track(TrackStatus.ENCODING).requireVisibleTo(OTHER))
        .isInstanceOf(TrackNotVisibleException.class);
    track(TrackStatus.READY).requireVisibleTo(OTHER);
  }

  // ---------------------------------------------------------------- who may change it

  @Test
  void the_owner_may_change_a_track_in_any_status() {
    for (TrackStatus status : TrackStatus.values()) {
      track(status).requireOwnedBy(OWNER);
    }
  }

  @Test
  void someone_else_is_refused_on_a_published_track_and_told_it_does_not_exist_otherwise() {
    assertThatThrownBy(() -> track(TrackStatus.READY).requireOwnedBy(OTHER))
        .isInstanceOf(NotTrackOwnerException.class);
    for (TrackStatus status :
        List.of(TrackStatus.DRAFT, TrackStatus.ENCODING, TrackStatus.FAILED)) {
      assertThatThrownBy(() -> track(status).requireOwnedBy(OTHER))
          .isInstanceOf(TrackNotVisibleException.class);
    }
  }

  @Test
  void nobody_is_the_owner_of_a_track_by_being_nobody() {
    assertThat(track(TrackStatus.READY).isOwnedBy(null)).isFalse();
    assertThatThrownBy(() -> track(TrackStatus.READY).requireOwnedBy(null))
        .isInstanceOf(NotTrackOwnerException.class);
  }

  // ---------------------------------------------------------------- playable

  @Test
  void only_a_ready_track_is_playable() {
    ready().requireReady();
    for (TrackStatus status :
        List.of(TrackStatus.DRAFT, TrackStatus.ENCODING, TrackStatus.FAILED)) {
      assertThatThrownBy(() -> track(status).requireReady())
          .isInstanceOf(TrackNotReadyException.class);
    }
  }

  // ---------------------------------------------------------------- failure reason

  @Test
  void only_the_owner_of_a_failed_track_may_read_why() {
    Track failed =
        Track.rehydrate(10L, "t", TrackStatus.FAILED, null, "bad codec", OWNER, List.of());

    assertThat(failed.failureReasonFor(OWNER)).contains("bad codec");
    assertThat(failed.failureReasonFor(OTHER)).isEmpty();
    assertThat(failed.failureReasonFor(null)).isEmpty();
    assertThat(track(TrackStatus.ENCODING).failureReasonFor(OWNER)).isEmpty();
  }

  // ---------------------------------------------------------------- details

  @Test
  void renaming_trims_and_validates() {
    Track track = track(TrackStatus.READY);

    track.rename("  New  ");

    assertThat(track.title()).isEqualTo("New");
    assertThatThrownBy(() -> track.rename("")).isInstanceOf(InvalidInputException.class);
    assertThat(track.title()).isEqualTo("New");
  }

  @Test
  void featured_artists_collapse_duplicates_and_may_be_cleared() {
    Track track = track(TrackStatus.READY);

    track.replaceFeaturedArtists(List.of(9L, 12L, 9L));
    assertThat(track.featuredArtistIds()).containsExactly(9L, 12L);

    track.replaceFeaturedArtists(List.of());
    assertThat(track.featuredArtistIds()).isEmpty();
  }

  @Test
  void featured_artists_may_not_include_the_owner_be_null_or_exceed_the_limit() {
    Track track = track(TrackStatus.READY);

    assertThatThrownBy(() -> track.replaceFeaturedArtists(List.of(OWNER)))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> track.replaceFeaturedArtists(null))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> track.replaceFeaturedArtists(Arrays.asList(9L, null)))
        .isInstanceOf(InvalidInputException.class);
    List<Long> eleven = java.util.stream.LongStream.rangeClosed(100, 110).boxed().toList();
    assertThatThrownBy(() -> track.replaceFeaturedArtists(eleven))
        .isInstanceOf(InvalidInputException.class);
    track.replaceFeaturedArtists(
        java.util.stream.LongStream.rangeClosed(100, 109).boxed().toList());
    assertThat(track.featuredArtistIds()).hasSize(10);
  }

  @Test
  void the_problems_are_listed_so_a_caller_can_report_them_together() {
    List<Issue> issues = Track.titleIssues(null);

    assertThat(issues).extracting(Issue::field).containsExactly("title");
    assertThat(Track.featuredArtistIssues(List.of(OWNER), OWNER))
        .extracting(Issue::field)
        .containsExactly("featuredArtistIds");
    assertThat(Track.featuredArtistIssues(List.of(9L), OWNER)).isEmpty();
  }

  // ---------------------------------------------------------------- lifecycle

  @Test
  void a_draft_starts_encoding() {
    Track track = track(TrackStatus.DRAFT);

    track.startEncoding();

    assertThat(track.status()).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void only_a_draft_may_start_encoding() {
    for (TrackStatus status :
        List.of(TrackStatus.ENCODING, TrackStatus.READY, TrackStatus.FAILED)) {
      Track track = track(status);
      assertThatThrownBy(track::startEncoding).isInstanceOf(IllegalTrackTransitionException.class);
      assertThat(track.status()).isEqualTo(status);
    }
  }

  @Test
  void an_encoding_track_becomes_ready_with_its_stream_key_and_forgets_an_old_failure() {
    Track track =
        Track.rehydrate(10L, "t", TrackStatus.ENCODING, null, "left over", OWNER, List.of());

    boolean changed = track.completeTranscode("tracks/10/audio.ogg");

    assertThat(changed).isTrue();
    assertThat(track.status()).isEqualTo(TrackStatus.READY);
    assertThat(track.streamKey()).isEqualTo("tracks/10/audio.ogg");
    assertThat(track.failureReason()).isNull();
  }

  @Test
  void the_same_finished_result_twice_changes_nothing() {
    Track track = ready();

    assertThat(track.completeTranscode("tracks/10/audio.ogg")).isFalse();
    assertThat(track.status()).isEqualTo(TrackStatus.READY);
  }

  @Test
  void a_different_result_for_a_ready_track_or_a_result_for_any_other_status_is_refused() {
    assertThatThrownBy(() -> ready().completeTranscode("tracks/other.ogg"))
        .isInstanceOf(IllegalTrackTransitionException.class);
    for (TrackStatus status : List.of(TrackStatus.DRAFT, TrackStatus.FAILED)) {
      Track track = track(status);
      assertThatThrownBy(() -> track.completeTranscode("tracks/10/audio.ogg"))
          .isInstanceOf(IllegalTrackTransitionException.class);
      assertThat(track.status()).isEqualTo(status);
    }
  }

  @Test
  void a_finished_transcode_needs_the_key_of_its_output() {
    assertThatThrownBy(() -> track(TrackStatus.ENCODING).completeTranscode(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> track(TrackStatus.ENCODING).completeTranscode(null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void an_encoding_track_fails_and_keeps_at_most_a_thousand_characters_of_the_reason() {
    Track track = track(TrackStatus.ENCODING);

    boolean changed = track.failTranscode("x".repeat(5000));

    assertThat(changed).isTrue();
    assertThat(track.status()).isEqualTo(TrackStatus.FAILED);
    assertThat(track.failureReason()).hasSize(Track.MAX_FAILURE_REASON_LENGTH);
  }

  @Test
  void a_late_failure_never_undoes_a_track_that_works() {
    for (TrackStatus status : List.of(TrackStatus.DRAFT, TrackStatus.READY, TrackStatus.FAILED)) {
      Track track = track(status);

      assertThat(track.failTranscode("boom")).isFalse();
      assertThat(track.status()).isEqualTo(status);
      assertThat(track.failureReason()).isNull();
    }
  }

  @Test
  void a_failure_without_a_reason_is_still_a_failure() {
    Track track = track(TrackStatus.ENCODING);

    assertThat(track.failTranscode(null)).isTrue();
    assertThat(track.status()).isEqualTo(TrackStatus.FAILED);
    assertThat(track.failureReason()).isNull();
  }
}
