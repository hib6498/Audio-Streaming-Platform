package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import org.junit.jupiter.api.Test;

/** Keeps the fake honest: it must pass the same contract as the real adapter. */
class InMemoryObjectStorageTest extends ObjectStorageContract {
  private final InMemoryObjectStorage storage = new InMemoryObjectStorage(Clock.systemUTC());

  @Override
  protected ObjectStorage storage() {
    return storage;
  }

  @Override
  protected void clientUploads(StorageKey key, byte[] bytes, String contentType) {
    storage.clientUploads(key, bytes, contentType);
  }

  @Test
  void a_put_whose_length_is_wrong_is_refused_like_the_real_storage_would() {
    StorageKey key = StorageKey.assets("artwork/f1/a.png");

    assertThatThrownBy(
            () -> storage.put(key, new ByteArrayInputStream(new byte[] {1, 2, 3}), 10, "image/png"))
        .isInstanceOf(StorageException.class);
    assertThat(storage.contains(key)).isFalse();
  }
}
