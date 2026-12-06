package com.akash.auth_microservice.store;

import com.akash.auth_microservice.exceptions.StorageException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** An {@link ObjectStorage} that keeps everything in memory, for tests of the code that uses it. */
public class InMemoryObjectStorage implements ObjectStorage {
  private record Entry(byte[] bytes, String contentType) {}

  private final Map<StorageKey, Entry> objects = new ConcurrentHashMap<>();
  private volatile StorageException failure;

  /** Makes every following call fail like an unreachable store, until {@link #recover()}. */
  public void failAllCalls(StorageException failure) {
    this.failure = failure;
  }

  public void recover() {
    this.failure = null;
  }

  public boolean contains(StorageKey key) {
    return objects.containsKey(key);
  }

  public int count() {
    return objects.size();
  }

  public String contentTypeOf(StorageKey key) {
    return objects.get(key).contentType();
  }

  @Override
  public void put(StorageKey key, InputStream content, long sizeBytes, String contentType) {
    failIfBroken();
    byte[] bytes;
    try (content) {
      bytes = content.readAllBytes();
    } catch (IOException e) {
      throw new StorageException("Could not read the content to store", e);
    }
    if (bytes.length != sizeBytes) {
      throw new StorageException(
          "Declared " + sizeBytes + " bytes but the content has " + bytes.length, null);
    }
    objects.put(key, new Entry(bytes, contentType));
  }

  @Override
  public Optional<StoredObject> get(StorageKey key) {
    failIfBroken();
    return Optional.ofNullable(objects.get(key))
        .map(
            entry ->
                new StoredObject(
                    new ByteArrayInputStream(Arrays.copyOf(entry.bytes(), entry.bytes().length)),
                    entry.bytes().length,
                    entry.contentType()));
  }

  @Override
  public void delete(StorageKey key) {
    failIfBroken();
    objects.remove(key);
  }

  private void failIfBroken() {
    if (failure != null) throw failure;
  }
}
