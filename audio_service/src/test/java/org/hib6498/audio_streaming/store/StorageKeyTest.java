package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.hib6498.audio_streaming.store.StorageKey.Area;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StorageKeyTest {

  @Test
  void keeps_the_area_and_the_path() {
    StorageKey key = StorageKey.tracks("uploads/42/source");

    assertThat(key.area()).isEqualTo(Area.TRACKS);
    assertThat(key.path()).isEqualTo("uploads/42/source");
  }

  @Test
  void the_same_path_in_two_areas_is_two_keys() {
    assertThat(StorageKey.tracks("a/b")).isNotEqualTo(StorageKey.assets("a/b"));
    assertThat(StorageKey.assets("a/b")).isEqualTo(StorageKey.assets("a/b"));
  }

  @Test
  void accepts_the_keys_the_application_builds_from_ids() {
    assertThat(StorageKey.tracks("tracks/42/audio.ogg").path()).isEqualTo("tracks/42/audio.ogg");
    assertThat(StorageKey.assets("artwork/tracks/42/6f1c.png").path())
        .isEqualTo("artwork/tracks/42/6f1c.png");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "   ",
        "/leading",
        "trailing/",
        "double//slash",
        "back\\slash",
        "../escape",
        "a/../b",
        "a/./b",
        "tab\there",
        "nul\u0000byte"
      })
  void rejects_paths_that_could_escape_or_confuse_the_store(String path) {
    assertThatThrownBy(() -> StorageKey.tracks(path)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejects_a_path_longer_than_1024_characters() {
    assertThatThrownBy(() -> StorageKey.tracks("a".repeat(1025)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(StorageKey.tracks("a".repeat(1024)).path()).hasSize(1024);
  }

  @Test
  void rejects_null_parts() {
    assertThatThrownBy(() -> new StorageKey(null, "a")).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new StorageKey(Area.TRACKS, null))
        .isInstanceOf(NullPointerException.class);
  }
}
