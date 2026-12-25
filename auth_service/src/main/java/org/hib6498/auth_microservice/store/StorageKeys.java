package org.hib6498.auth_microservice.store;

import java.util.Objects;
import java.util.UUID;

/**
 * The only place that decides what an object key looks like. Keys are built from ids and a random
 * version, never from user-supplied text.
 */
public final class StorageKeys {
  private StorageKeys() {}

  /**
   * A new avatar image of a user. Every replacement gets a new key (the version), so an old and a
   * new image never overwrite each other and a failed request cannot corrupt the current one. The
   * extension must come from the server's own idea of the file type, never from the client.
   */
  public static StorageKey avatar(Long userId, UUID version, String extension) {
    Objects.requireNonNull(userId, "userId");
    return new StorageKey("avatars/users/" + userId + "/" + version + "." + extension);
  }
}
