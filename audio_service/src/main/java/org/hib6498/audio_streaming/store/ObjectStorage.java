package org.hib6498.audio_streaming.store;

import java.io.InputStream;
import java.time.Duration;
import java.util.Optional;

/**
 * The only way the application touches stored files. Written in business terms: nothing here
 * mentions buckets, SDK types or file systems, so the implementation can change without the callers
 * noticing. Failures of the store itself are {@link StorageException}; a missing object is never a
 * failure (it is an empty {@link Optional}, and deleting it is a no-op).
 */
public interface ObjectStorage {

  /** A short-lived way for a client to send a file straight to storage, bypassing the API. */
  UploadTicket createUploadTicket(
      StorageKey key, String contentType, long sizeBytes, Duration validFor);

  /** A short-lived bearer link to read one object. */
  SignedUrl createDownloadUrl(StorageKey key, Duration validFor);

  /** Size and type of the object, or empty if it does not exist. */
  Optional<ObjectInfo> stat(StorageKey key);

  /** Stores the content, replacing any object at the key. {@code sizeBytes} must be exact. */
  void put(StorageKey key, InputStream content, long sizeBytes, String contentType);

  /** The object, or empty if it does not exist. The caller must close the result. */
  Optional<StoredObject> get(StorageKey key);

  /** Removes the object; removing one that does not exist is fine. */
  void delete(StorageKey key);
}
