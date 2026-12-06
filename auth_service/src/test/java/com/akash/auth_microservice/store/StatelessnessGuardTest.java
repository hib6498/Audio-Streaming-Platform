package com.akash.auth_microservice.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Keeps the service stateless: it runs as many identical instances as needed, so nothing a user
 * uploads may live on one instance's disk, and only the storage adapter may know which object
 * store is behind the port. Reads the source files; needs no Spring context and no Docker.
 */
class StatelessnessGuardTest {
  private static final Path SOURCES = Path.of("src/main/java");

  @Test
  void only_the_s3_adapter_knows_the_aws_sdk() throws IOException {
    List<Path> offenders = filesContaining("software.amazon.awssdk");

    assertThat(offenders)
        .as("classes outside store/s3 that import the AWS SDK")
        .allMatch(path -> path.toString().replace('\\', '/').contains("/store/s3/"));
  }

  @Test
  void no_class_reads_or_writes_the_local_file_system() throws IOException {
    for (String token :
        List.of(
            "java.nio.file",
            "java.io.File",
            "FileSystemResource",
            "FileOutputStream",
            "FileInputStream")) {
      assertThat(filesContaining(token))
          .as("classes that use '%s' (user content must go through the storage port)", token)
          .isEmpty();
    }
  }

  private static List<Path> filesContaining(String text) throws IOException {
    assertThat(SOURCES).as("run the tests from the service's own directory").isDirectory();
    try (Stream<Path> files = Files.walk(SOURCES)) {
      return files
          .filter(path -> path.toString().endsWith(".java"))
          .filter(
              path -> {
                try {
                  return Files.readString(path).contains(text);
                } catch (IOException e) {
                  throw new java.io.UncheckedIOException(e);
                }
              })
          .toList();
    }
  }
}
