package org.hib6498.audio_streaming.store;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An {@link ObjectStorage} that keeps everything in memory, for tests of the code that uses the
 * port. Tickets and download links are made-up URLs. {@link #clientUploads} plays the part of the
 * browser that PUTs the file to the ticket's URL.
 */
public class InMemoryObjectStorage implements ObjectStorage {
  private record Entry(byte[] bytes, String contentType) {}

  private final Map<StorageKey, Entry> objects = new ConcurrentHashMap<>();
  private final Clock clock;

  public InMemoryObjectStorage(Clock clock) {
    this.clock = clock;
  }

  /** What the client does with an {@link UploadTicket}: sends the file straight to storage. */
  public void clientUploads(StorageKey key, byte[] bytes, String contentType) {
    objects.put(key, new Entry(bytes.clone(), contentType));
  }

  public boolean contains(StorageKey key) {
    return objects.containsKey(key);
  }

  public int count() {
    return objects.size();
  }

  @Override
  public UploadTicket createUploadTicket(
      StorageKey key, String contentType, long sizeBytes, Duration validFor) {
    return new UploadTicket(
        urlOf("upload", key), Map.of("Content-Type", contentType), clock.instant().plus(validFor));
  }

  @Override
  public SignedUrl createDownloadUrl(StorageKey key, Duration validFor) {
    return new SignedUrl(urlOf("download", key), clock.instant().plus(validFor));
  }

  @Override
  public Optional<ObjectInfo> stat(StorageKey key) {
    return Optional.ofNullable(objects.get(key))
        .map(entry -> new ObjectInfo(entry.bytes().length, entry.contentType()));
  }

  @Override
  public void put(StorageKey key, InputStream content, long sizeBytes, String contentType) {
    byte[] bytes;
    try (content) {
      bytes = content.readAllBytes();
    } catch (IOException e) {
      throw new StorageException("Could not read the content to store", e);
    }
    if (bytes.length != sizeBytes) {
      throw new StorageException(
          "Declared " + sizeBytes + " bytes but the content has " + bytes.length);
    }
    objects.put(key, new Entry(bytes, contentType));
  }

  @Override
  public Optional<StoredObject> get(StorageKey key) {
    return Optional.ofNullable(objects.get(key))
        .map(entry ->
            new StoredObject(
                new ByteArrayInputStream(Arrays.copyOf(entry.bytes(), entry.bytes().length)),
                entry.bytes().length,
                entry.contentType()));
  }

  @Override
  public void delete(StorageKey key) {
    objects.remove(key);
  }

  private static URL urlOf(String verb, StorageKey key) {
    try {
      return URI.create(
              "http://fake-storage.test/"
                  + verb
                  + "/"
                  + key.area()
                  + "/"
                  + key.path()
                  + "?sig=fake")
          .toURL();
    } catch (java.net.MalformedURLException e) {
      throw new IllegalStateException(e);
    }
  }
}
