package com.akash.auth_microservice.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AvatarStorageTest {

  @TempDir Path dir;

  @Test
  void a_saved_avatar_gets_a_fresh_name_with_the_given_extension_and_can_be_read_back()
      throws Exception {
    AvatarStorage storage = new AvatarStorage(dir.toString());

    String first = storage.save(new ByteArrayInputStream(new byte[] {1, 2, 3}), "png");
    String second = storage.save(new ByteArrayInputStream(new byte[] {4}), "png");

    assertThat(first).endsWith(".png").isNotEqualTo(second);
    assertThat(storage.find(first)).isPresent();
    assertThat(Files.readAllBytes(dir.resolve(first))).containsExactly(1, 2, 3);
  }

  @Test
  void the_store_directory_is_created_when_it_does_not_exist_yet() {
    AvatarStorage storage = new AvatarStorage(dir.resolve("new/avatars").toString());

    String name = storage.save(new ByteArrayInputStream(new byte[] {1}), "jpg");

    assertThat(storage.find(name)).isPresent();
  }

  @Test
  void deleting_removes_the_file_and_a_missing_file_is_not_an_error() {
    AvatarStorage storage = new AvatarStorage(dir.toString());
    String name = storage.save(new ByteArrayInputStream(new byte[] {1}), "webp");

    storage.delete(name);
    storage.delete(name);

    assertThat(storage.find(name)).isEmpty();
  }

  @Test
  void a_name_that_points_outside_the_store_is_never_resolved() throws Exception {
    Files.writeString(dir.getParent().resolve("secret.txt"), "secret");
    AvatarStorage storage = new AvatarStorage(dir.toString());

    assertThat(storage.find("../secret.txt")).isEmpty();
    assertThat(storage.find("sub/../../secret.txt")).isEmpty();
    assertThat(storage.find(dir.getParent().resolve("secret.txt").toString())).isEmpty();
    assertThat(storage.find("")).isEmpty();
    assertThat(storage.find(null)).isEmpty();
    storage.delete("../secret.txt");
    assertThat(Files.exists(dir.getParent().resolve("secret.txt"))).isTrue();
  }
}
