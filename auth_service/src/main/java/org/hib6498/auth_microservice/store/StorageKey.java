package org.hib6498.auth_microservice.store;

import java.util.Objects;

/**
 * Where an object lives inside the assets bucket. Paths are built from ids, never from user text;
 * this type refuses anything that could escape or confuse the store.
 */
public record StorageKey(String path) {
  private static final int MAX_LENGTH = 1024;

  public StorageKey {
    Objects.requireNonNull(path, "path");
    if (path.isBlank() || path.length() > MAX_LENGTH) {
      throw new IllegalArgumentException(
          "A storage path must be 1 to " + MAX_LENGTH + " characters");
    }
    if (path.startsWith("/") || path.endsWith("/") || path.contains("//") || path.contains("\\")) {
      throw new IllegalArgumentException("Malformed storage path: " + path);
    }
    for (String segment : path.split("/")) {
      if (segment.equals(".") || segment.equals("..")) {
        throw new IllegalArgumentException("Malformed storage path: " + path);
      }
    }
    if (path.chars().anyMatch(c -> c < 0x20 || c == 0x7f)) {
      throw new IllegalArgumentException("A storage path must not contain control characters");
    }
  }

  @Override
  public String toString() {
    return path;
  }
}
