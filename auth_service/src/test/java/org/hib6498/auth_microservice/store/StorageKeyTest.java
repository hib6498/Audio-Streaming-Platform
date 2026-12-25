package org.hib6498.auth_microservice.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StorageKeyTest {

  @Test
  void an_avatar_key_is_built_from_the_user_id_and_a_version() {
    UUID version = UUID.fromString("6f1c2a52-0b1d-4f43-9d3e-5a1b7a0c9e11");

    StorageKey key = StorageKeys.avatar(7L, version, "png");

    assertThat(key.path()).isEqualTo("avatars/users/7/6f1c2a52-0b1d-4f43-9d3e-5a1b7a0c9e11.png");
  }

  @Test
  void two_versions_never_share_a_key() {
    assertThat(StorageKeys.avatar(7L, UUID.randomUUID(), "png"))
        .isNotEqualTo(StorageKeys.avatar(7L, UUID.randomUUID(), "png"));
  }

  @Test
  void a_missing_user_id_is_rejected() {
    assertThatThrownBy(() -> StorageKeys.avatar(null, UUID.randomUUID(), "png"))
        .isInstanceOf(NullPointerException.class);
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
    assertThatThrownBy(() -> new StorageKey(path)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejects_a_path_longer_than_1024_characters() {
    assertThatThrownBy(() -> new StorageKey("a".repeat(1025)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(new StorageKey("a".repeat(1024)).path()).hasSize(1024);
  }
}
