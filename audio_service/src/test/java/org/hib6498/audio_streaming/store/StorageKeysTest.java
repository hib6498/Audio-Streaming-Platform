package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Phase 1 / Step 6: object keys come from ids only. Plain unit test. */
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
}
