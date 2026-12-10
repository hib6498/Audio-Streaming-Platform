package org.hib6498.audio_streaming.playlist.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.junit.jupiter.api.Test;

/** A playlist's rules, with no framework and no database. */
class PlaylistTest {

  private static final long OWNER = 7L;

  private static Playlist stored() {
    return Playlist.rehydrate(5L, OWNER, "Road trip", "Long drives");
  }

  private static InvalidInputException rejected(Runnable action) {
    try {
      action.run();
    } catch (InvalidInputException e) {
      return e;
    }
    throw new AssertionError("expected the input to be rejected");
  }

  // ---------------------------------------------------------------- creating

  @Test
  void a_new_playlist_is_trimmed_and_owned_by_its_creator() {
    Playlist playlist = Playlist.create(OWNER, "  Road trip \n", "  Long drives ");

    assertThat(playlist.title()).isEqualTo("Road trip");
    assertThat(playlist.description()).isEqualTo("Long drives");
    assertThat(playlist.ownerId()).isEqualTo(OWNER);
    assertThat(playlist.id()).isNull();
  }

  @Test
  void a_missing_or_blank_description_means_no_description() {
    assertThat(Playlist.create(OWNER, "A", null).description()).isNull();
    assertThat(Playlist.create(OWNER, "B", "   ").description()).isNull();
  }

  @Test
  void the_limits_are_inclusive() {
    Playlist playlist = Playlist.create(OWNER, "t".repeat(255), "d".repeat(255));

    assertThat(playlist.title()).hasSize(255);
    assertThat(playlist.description()).hasSize(255);
  }

  @Test
  void every_problem_is_reported_at_once() {
    InvalidInputException e =
        rejected(() -> Playlist.create(OWNER, "   ", "d".repeat(256)));

    assertThat(e.issues()).extracting(Issue::field).containsExactly("title", "description");
  }

  @Test
  void a_missing_or_too_long_title_is_rejected() {
    assertThat(rejected(() -> Playlist.create(OWNER, null, null)).issues())
        .extracting(Issue::message)
        .containsExactly("must not be null");
    assertThat(rejected(() -> Playlist.create(OWNER, "t".repeat(256), null)).issues())
        .extracting(Issue::field)
        .containsExactly("title");
  }

  @Test
  void a_playlist_without_an_owner_cannot_be_created() {
    assertThatThrownBy(() -> Playlist.create(null, "A", null))
        .isInstanceOf(NullPointerException.class);
  }

  // ---------------------------------------------------------------- ownership

  @Test
  void only_the_owner_owns_it_and_anonymous_owns_nothing() {
    Playlist playlist = stored();

    assertThat(playlist.isOwnedBy(OWNER)).isTrue();
    assertThat(playlist.isOwnedBy(8L)).isFalse();
    assertThat(playlist.isOwnedBy(null)).isFalse();
  }

  @Test
  void someone_else_is_refused_with_the_contract_message_and_code() {
    assertThatThrownBy(() -> stored().requireOwnedBy(8L))
        .isInstanceOfSatisfying(
            NotPlaylistOwnerException.class,
            e -> {
              assertThat(e.code()).isEqualTo("FORBIDDEN");
              assertThat(e).hasMessage("You do not own this playlist");
            });
    stored().requireOwnedBy(OWNER);
  }

  // ---------------------------------------------------------------- editing

  @Test
  void a_field_that_is_not_given_is_left_alone() {
    Playlist playlist = stored();

    playlist.edit(true, "  Night drive ", false, null);

    assertThat(playlist.title()).isEqualTo("Night drive");
    assertThat(playlist.description()).isEqualTo("Long drives");
  }

  @Test
  void a_description_given_as_null_clears_it() {
    Playlist playlist = stored();

    playlist.edit(false, null, true, null);

    assertThat(playlist.description()).isNull();
    assertThat(playlist.title()).isEqualTo("Road trip");
  }

  @Test
  void a_title_given_as_null_is_rejected_and_nothing_changes() {
    Playlist playlist = stored();

    InvalidInputException e = rejected(() -> playlist.edit(true, null, true, "changed"));

    assertThat(e.issues()).extracting(Issue::field).containsExactly("title");
    assertThat(playlist.title()).isEqualTo("Road trip");
    assertThat(playlist.description()).isEqualTo("Long drives");
  }

  @Test
  void an_edit_that_gives_nothing_is_rejected() {
    InvalidInputException e = rejected(() -> stored().edit(false, null, false, null));

    assertThat(e.issues()).extracting(Issue::field).containsExactly("body");
  }

  @Test
  void a_stored_playlist_is_not_re_checked_when_loaded() {
    Playlist playlist = Playlist.rehydrate(1L, OWNER, "x".repeat(300), null);

    assertThat(playlist.title()).hasSize(300);
  }
}
