package org.hib6498.audio_streaming.store;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

@Service
public class StorageService {
  private final Path artworkStoragePath;

  public StorageService(@Value("${ARTWORK_STORAGE_LOCATION}") String artworkStorageLoc) {
    artworkStoragePath = Paths.get(artworkStorageLoc);
  }

  /** The extension must come from the server's own idea of the file type, never from the client. */
  public String saveArtwork(InputStream content, String extension) {
    Path path = artworkStoragePath.resolve(UUID.randomUUID() + "." + extension);
    try {
      Files.copy(content, path);
    } catch (IOException e) {
      throw new StorageException("Failed to save the artwork");
    }
    return path.toString();
  }

  public void deleteArtwork(String fileLoc) {
    try {
      Files.deleteIfExists(Paths.get(fileLoc));
    } catch (IOException e) {
      throw new StorageException("Failed to delete the artwork");
    }
  }

  public Resource loadAsResource(String fileLoc) {
    try {
      Path file = Paths.get(fileLoc);
      Resource resource = new UrlResource(file.toUri());
      if (resource.exists() || resource.isReadable()) {
        return resource;
      } else {
        throw new RuntimeException("Could not read file: " + fileLoc);
      }
    } catch (MalformedURLException e) {
      throw new RuntimeException("Could not read file: " + fileLoc, e);
    }
  }
}
