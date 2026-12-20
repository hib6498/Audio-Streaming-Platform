package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.hib6498.audio_streaming.store.StorageKey.Area;
import org.junit.jupiter.api.Test;

/** object keys come from ids only. Plain unit test. */
class StorageKeysTest {

  @Test
  void upload_key_is_built_from_the_track_id_only() {
    assertThat(StorageKeys.uploadKey(10L)).isEqualTo("uploads/10/source");
  }

  @Test
  void stream_key_is_built_from_the_track_id_only() {
    assertThat(StorageKeys.streamKey(10L)).isEqualTo("tracks/10/audio.ogg");
  }

  @Test
  void keys_only_contain_url_safe_characters() {
    for (long id : new long[] {1L, 42L, Long.MAX_VALUE}) {
      assertThat(StorageKeys.uploadKey(id)).matches("[A-Za-z0-9/_.-]+");
      assertThat(StorageKeys.streamKey(id)).matches("[A-Za-z0-9/_.-]+");
    }
  }

  @Test
  void upload_and_stream_keys_of_the_same_track_differ() {
    assertThat(StorageKeys.uploadKey(10L)).isNotEqualTo(StorageKeys.streamKey(10L));
  }

  @Test
  void different_tracks_never_share_a_key() {
    assertThat(StorageKeys.uploadKey(10L)).isNotEqualTo(StorageKeys.uploadKey(11L));
    assertThat(StorageKeys.streamKey(10L)).isNotEqualTo(StorageKeys.streamKey(11L));
  }

  @Test
  void a_missing_track_id_is_rejected() {
    assertThatThrownBy(() -> StorageKeys.uploadKey(null)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> StorageKeys.streamKey(null)).isInstanceOf(NullPointerException.class);
  }

  @Test
  void typed_audio_keys_live_in_the_tracks_area() {
    assertThat(StorageKeys.uploadObject(10L)).isEqualTo(StorageKey.tracks("uploads/10/source"));
    assertThat(StorageKeys.streamObject(10L)).isEqualTo(StorageKey.tracks("tracks/10/audio.ogg"));
  }

  @Test
  void artwork_lives_in_the_assets_area_under_the_track_and_a_version() {
    UUID version = UUID.fromString("6f1c2a52-0b1d-4f43-9d3e-5a1b7a0c9e11");

    StorageKey key = StorageKeys.trackArtwork(10L, version, "png");

    assertThat(key.area()).isEqualTo(Area.ASSETS);
    assertThat(key.path()).isEqualTo("artwork/tracks/10/6f1c2a52-0b1d-4f43-9d3e-5a1b7a0c9e11.png");
  }

  @Test
  void two_versions_of_the_same_artwork_never_share_a_key() {
    assertThat(StorageKeys.trackArtwork(10L, UUID.randomUUID(), "png"))
        .isNotEqualTo(StorageKeys.trackArtwork(10L, UUID.randomUUID(), "png"));
  }

  @Test
  void a_missing_track_id_is_rejected_for_the_typed_keys_too() {
    assertThatThrownBy(() -> StorageKeys.uploadObject(null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> StorageKeys.trackArtwork(null, UUID.randomUUID(), "png"))
        .isInstanceOf(NullPointerException.class);
  }
}
