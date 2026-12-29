package org.hib6498.engagement.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Token verification must not differ between the services that accept the same tokens, so these
 * files have to match audio_service's, apart from the application's package name.
 */
class CopyGuardTest {
  private static final List<String> COPIES =
      List.of(
          "security/JWTFilter.java",
          "security/JWTUtils.java",
          "security/AuthRSAPublicKey.java",
          "security/AuthenticatedUser.java",
          "exceptions/ApiException.java",
              "exceptions/TooManyRequestsException.java",
              "api/PageParams.java",
              "api/PageResponse.java");

  @Test
  void the_copies_are_still_identical() throws IOException {
    for (String file : COPIES) {
      assertThat(read("src/main/java/org/hib6498/engagement/" + file, "engagement"))
          .as(file)
          .isEqualTo(
              read(
                  "../audio_service/src/main/java/org/hib6498/audio_streaming/" + file,
                  "audio_streaming"));
    }
  }

  private static String read(String path, String application) throws IOException {
    return Files.readString(Path.of(path)).replace("org.hib6498." + application, "APP").strip();
  }
}
