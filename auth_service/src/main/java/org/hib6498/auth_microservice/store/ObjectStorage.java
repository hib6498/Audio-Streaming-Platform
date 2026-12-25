package org.hib6498.auth_microservice.store;

import java.io.InputStream;
import java.util.Optional;
import org.hib6498.auth_microservice.exceptions.StorageException;

/**
 * The only way this service touches stored files. Written in business terms: nothing here mentions
 * buckets, SDK types or file systems. Failures of the store itself are {@link StorageException}; a
 * missing object is never a failure (it is an empty {@link Optional}, and deleting it is a no-op).
 *
 * <p>This is the part of the audio service's port that the auth service needs: it never hands out
 * signed links, so it has no upload tickets or download URLs.
 */
public interface ObjectStorage {

  /** Stores the content, replacing any object at the key. {@code sizeBytes} must be exact. */
  void put(StorageKey key, InputStream content, long sizeBytes, String contentType);

  /** The object, or empty if it does not exist. The caller must close the result. */
  Optional<StoredObject> get(StorageKey key);

  /** Removes the object; removing one that does not exist is fine. */
  void delete(StorageKey key);
}
