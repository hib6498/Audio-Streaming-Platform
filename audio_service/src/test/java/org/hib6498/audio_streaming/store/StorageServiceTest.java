package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageServiceTest {

  @TempDir Path directory;

  @Test
  void saved_artwork_lands_in_the_artwork_directory_with_the_given_extension() throws Exception {
    StorageService service = new StorageService(directory.toString());

    String location = service.saveArtwork(new ByteArrayInputStream(new byte[] {1, 2, 3}), "png");

    Path saved = Path.of(location);
    assertThat(saved.getParent()).isEqualTo(directory);
    assertThat(saved.getFileName().toString()).endsWith(".png");
    assertThat(Files.readAllBytes(saved)).containsExactly(1, 2, 3);
  }

  @Test
  void every_save_gets_its_own_file() {
    StorageService service = new StorageService(directory.toString());

    String first = service.saveArtwork(new ByteArrayInputStream(new byte[] {1}), "png");
    String second = service.saveArtwork(new ByteArrayInputStream(new byte[] {2}), "png");

    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void saved_artwork_can_be_loaded_back() throws Exception {
    StorageService service = new StorageService(directory.toString());
    String location = service.saveArtwork(new ByteArrayInputStream(new byte[] {7, 8}), "webp");

    assertThat(service.loadAsResource(location).getContentAsByteArray()).containsExactly(7, 8);
  }

  @Test
  void deleting_artwork_removes_the_file_and_deleting_it_again_is_harmless() {
    StorageService service = new StorageService(directory.toString());
    String location = service.saveArtwork(new ByteArrayInputStream(new byte[] {1}), "jpg");

    service.deleteArtwork(location);
    service.deleteArtwork(location);

    assertThat(Path.of(location)).doesNotExist();
  }
}
