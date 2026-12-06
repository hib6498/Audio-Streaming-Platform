package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * What every {@link ObjectStorage} must do, whatever is behind it. The in-memory fake runs it in
 * every build; an adapter test against a real S3-compatible container can extend it too.
 */
public abstract class ObjectStorageContract {
  private static final byte[] BYTES = {1, 2, 3, 4, 5, 6, 7};

  protected abstract ObjectStorage storage();

  /** Plays the client that PUTs a file to the URL of an upload ticket. */
  protected abstract void clientUploads(StorageKey key, byte[] bytes, String contentType);

  @Test
  void a_stored_object_reports_its_size_and_type() {
    StorageKey key = StorageKey.assets("artwork/c1/a.png");

    storage().put(key, new ByteArrayInputStream(BYTES), BYTES.length, "image/png");

    assertThat(storage().stat(key))
        .hasValueSatisfying(
            info -> {
              assertThat(info.sizeBytes()).isEqualTo(BYTES.length);
              assertThat(info.contentType()).isEqualTo("image/png");
            });
  }

  @Test
  void a_stored_object_comes_back_unchanged() throws IOException {
    StorageKey key = StorageKey.assets("artwork/c2/a.png");
    storage().put(key, new ByteArrayInputStream(BYTES), BYTES.length, "image/png");

    Optional<StoredObject> stored = storage().get(key);

    assertThat(stored).isPresent();
    try (StoredObject object = stored.get()) {
      assertThat(object.content().readAllBytes()).isEqualTo(BYTES);
      assertThat(object.sizeBytes()).isEqualTo(BYTES.length);
      assertThat(object.contentType()).isEqualTo("image/png");
    }
  }

  @Test
  void a_missing_object_is_empty_not_an_error() {
    StorageKey key = StorageKey.assets("artwork/c3/missing.png");

    assertThat(storage().stat(key)).isEmpty();
    assertThat(storage().get(key)).isEmpty();
  }

  @Test
  void putting_again_replaces_the_object() {
    StorageKey key = StorageKey.assets("artwork/c4/a.png");
    storage().put(key, new ByteArrayInputStream(BYTES), BYTES.length, "image/png");

    byte[] other = {9, 9};
    storage().put(key, new ByteArrayInputStream(other), other.length, "image/jpeg");

    assertThat(storage().stat(key))
        .hasValueSatisfying(
            info -> {
              assertThat(info.sizeBytes()).isEqualTo(2);
              assertThat(info.contentType()).isEqualTo("image/jpeg");
            });
  }

  @Test
  void deleting_removes_the_object_and_deleting_again_is_fine() {
    StorageKey key = StorageKey.assets("artwork/c5/a.png");
    storage().put(key, new ByteArrayInputStream(BYTES), BYTES.length, "image/png");

    storage().delete(key);
    storage().delete(key);

    assertThat(storage().stat(key)).isEmpty();
  }

  @Test
  void deleting_something_that_never_existed_is_fine() {
    storage().delete(StorageKey.assets("artwork/c6/never.png"));
  }

  @Test
  void the_same_path_in_two_areas_is_two_objects() {
    StorageKey tracks = StorageKey.tracks("shared/c7");
    StorageKey assets = StorageKey.assets("shared/c7");
    storage().put(tracks, new ByteArrayInputStream(BYTES), BYTES.length, "audio/ogg");

    assertThat(storage().stat(tracks)).isPresent();
    assertThat(storage().stat(assets)).isEmpty();
  }

  @Test
  void an_upload_ticket_is_a_put_with_the_content_type_and_an_expiry() {
    StorageKey key = StorageKey.tracks("uploads/c8/source");
    Instant before = Instant.now();

    UploadTicket ticket = storage().createUploadTicket(key, "audio/mpeg", 1234, Duration.ofMinutes(20));

    assertThat(ticket.url()).isNotNull();
    assertThat(ticket.headers()).containsEntry("Content-Type", "audio/mpeg");
    assertThat(ticket.expiresAt())
        .isBetween(before.plus(Duration.ofMinutes(19)), Instant.now().plus(Duration.ofMinutes(21)));
  }

  @Test
  void what_the_client_uploads_through_a_ticket_can_be_found_afterwards() {
    StorageKey key = StorageKey.tracks("uploads/c9/source");
    storage().createUploadTicket(key, "audio/mpeg", BYTES.length, Duration.ofMinutes(20));
    assertThat(storage().stat(key)).isEmpty();

    clientUploads(key, BYTES, "audio/mpeg");

    assertThat(storage().stat(key))
        .hasValueSatisfying(info -> assertThat(info.sizeBytes()).isEqualTo(BYTES.length));
  }

  @Test
  void a_download_url_expires_when_asked() {
    StorageKey key = StorageKey.tracks("tracks/c10/audio.ogg");
    Instant before = Instant.now();

    SignedUrl url = storage().createDownloadUrl(key, Duration.ofMinutes(20));

    assertThat(url.url()).isNotNull();
    assertThat(url.expiresAt())
        .isBetween(before.plus(Duration.ofMinutes(19)), Instant.now().plus(Duration.ofMinutes(21)));
  }
}
