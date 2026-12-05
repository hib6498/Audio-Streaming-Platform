package com.akash.auth_microservice.user;

import com.akash.auth_microservice.exceptions.StorageException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/** Avatars as files inside STORAGE_LOCATION. Phase 2 moves this behind the storage port. */
@Service
public class AvatarStorage {
  private final Path root;

  public AvatarStorage(@Value("${STORAGE_LOCATION}") String storageLocation) {
    this.root = Paths.get(storageLocation).toAbsolutePath().normalize();
  }

  /** Stores the bytes under a fresh name and returns that name. */
  public String save(InputStream content, String extension) {
    String name = UUID.randomUUID() + "." + extension;
    try {
      Files.createDirectories(root);
      Files.copy(content, root.resolve(name));
      return name;
    } catch (IOException e) {
      throw new StorageException("Could not store the avatar", e);
    }
  }

  /** The stored file, or empty if the name is unknown or the file has gone missing. */
  public Optional<Resource> find(String name) {
    return resolve(name).filter(Files::isReadable).map(FileSystemResource::new);
  }

  public void delete(String name) {
    resolve(name)
        .ifPresent(path -> {
          try {
            Files.deleteIfExists(path);
          } catch (IOException e) {
            throw new StorageException("Could not delete the avatar", e);
          }
        });
  }

  /** A name that points outside the store (or holds a separator) is never resolved. */
  private Optional<Path> resolve(String name) {
    if (name == null || name.isBlank()) return Optional.empty();
    Path path = root.resolve(name).normalize();
    if (!path.startsWith(root) || !path.getParent().equals(root)) return Optional.empty();
    return Optional.of(path);
  }
}
