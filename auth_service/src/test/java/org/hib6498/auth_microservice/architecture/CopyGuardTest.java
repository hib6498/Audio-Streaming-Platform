package org.hib6498.auth_microservice.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Keeps the copies that audio_service and auth_service share identical (there is no shared library,
 * so a guard instead). Each file listed below exists in both services and must have the same
 * content, apart from the package line and the application's own package name. Edit one without the
 * other and this test fails in both services. A second test finds identical copies that are not
 * listed yet, so a new duplicate cannot slip in unguarded.
 *
 * <p>The test reads the other service's sources from the sibling directory of the monorepo.
 */
class CopyGuardTest {
  private static final String OTHER_SERVICE = "audio_service";
  private static final String OWN_PACKAGE_PATH = "org/hib6498/auth_microservice";
  private static final String OTHER_PACKAGE_PATH = "org/hib6498/audio_streaming";
  private static final boolean THIS_IS_AUDIO_SERVICE = false;

  /** {path in audio_service, path in auth_service}, under src/main/java/{package}. */
  private static final String[][] MAIN_COPIES = {
    {"utils/AfterCommit.java", "utils/AfterCommit.java"},
    {"utils/ImageSignature.java", "utils/ImageSignature.java"},
    {"utils/ImageCaching.java", "utils/ImageCaching.java"},
    {"exceptions/ApiException.java", "exceptions/ApiException.java"},
    {"exceptions/ValidationFailedException.java", "exceptions/ValidationFailedException.java"},
    {"security/ApiSecurityErrorHandler.java", "security/ApiSecurityErrorHandler.java"},
    {"store/StoredObject.java", "store/StoredObject.java"},
    {"outbox/OutboxMessageEntity.java", "outbox/OutboxMessageEntity.java"},
    {"outbox/OutboxQueue.java", "outbox/OutboxQueue.java"},
    {"outbox/OutboxRelay.java", "outbox/OutboxRelay.java"},
    {"outbox/OutboxRepository.java", "outbox/OutboxRepository.java"},
    {"outbox/OutboxWriter.java", "outbox/OutboxWriter.java"},
    {"outbox/OutboxMetrics.java", "outbox/OutboxMetrics.java"},
    {"security/ManagementAccess.java", "security/ManagementAccess.java"},
    {"security/TokenKeys.java", "utils/TokenKeys.java"},
    {"configs/ClockConfig.java", "config/ClockConfig.java"},
    {"configs/RedisClientConfig.java", "config/RedisClientConfig.java"},
    {"ratelimit/RateLimitPolicy.java", "ratelimit/RateLimitPolicy.java"},
    {"ratelimit/RateLimitDecision.java", "ratelimit/RateLimitDecision.java"},
    {"ratelimit/SharedRateLimiter.java", "ratelimit/SharedRateLimiter.java"},
    {"ratelimit/LocalRateLimiter.java", "ratelimit/LocalRateLimiter.java"},
    {"ratelimit/RedisRateLimiter.java", "ratelimit/RedisRateLimiter.java"},
    {"ratelimit/RateLimiter.java", "ratelimit/RateLimiter.java"},
    {"configs/CorrelationIdFilter.java", "config/CorrelationIdFilter.java"},
    {"configs/JacksonConfig.java", "config/JacksonConfig.java"},
    {"configs/CorsConfig.java", "security/CorsConfig.java"},
    {"store/s3/S3ClientConfig.java", "store/s3/S3ClientConfig.java"}
  };

  /** The same, under src/test/java/{package}. */
  private static final String[][] TEST_COPIES = {
    {"architecture/ArchitectureRules.java", "architecture/ArchitectureRules.java"},
    {"utils/ImageCachingTest.java", "utils/ImageCachingTest.java"},
    {"outbox/OutboxMetricsTest.java", "outbox/OutboxMetricsTest.java"},
    {"security/ManagementAccessTest.java", "security/ManagementAccessTest.java"},
    {"security/TokenKeysTest.java", "utils/TokenKeysTest.java"},
  };

  private final Path ownService = Path.of("").toAbsolutePath();
  private final Path otherService = ownService.resolveSibling(OTHER_SERVICE);

  @Test
  void the_copies_are_still_identical() throws IOException {
    assertThat(otherService)
        .as("this test compares with the sibling directory " + OTHER_SERVICE)
        .isDirectory();

    List<String> drift = new ArrayList<>();
    check("src/main/java", MAIN_COPIES, drift);
    check("src/test/java", TEST_COPIES, drift);

    assertThat(drift)
        .as(
            "change both copies, or neither. If the difference is meant, the file is not a copy any more: remove it from the list")
        .isEmpty();
  }

  @Test
  void no_identical_copy_is_missing_from_the_list() throws IOException {
    Path ownRoot = ownService.resolve("src/main/java").resolve(OWN_PACKAGE_PATH);
    Path otherRoot = otherService.resolve("src/main/java").resolve(OTHER_PACKAGE_PATH);
    assertThat(otherRoot).as("the other service's sources").isDirectory();

    Set<String> listed = new HashSet<>();
    for (String[] copy : MAIN_COPIES) listed.add(ownPath(copy));

    Map<String, Path> otherByName = byName(otherRoot);
    List<String> unlisted = new ArrayList<>();
    for (Map.Entry<String, Path> own : byName(ownRoot).entrySet()) {
      Path other = otherByName.get(own.getKey());
      if (other == null) continue;
      String relative = ownRoot.relativize(own.getValue()).toString().replace('\\', '/');
      if (!listed.contains(relative) && normalized(own.getValue()).equals(normalized(other))) {
        unlisted.add(relative);
      }
    }

    assertThat(unlisted)
        .as(
            "these files are identical in both services: add them to MAIN_COPIES in both CopyGuardTests")
        .isEmpty();
  }

  // ---------------------------------------------------------------- helpers

  private void check(String sourceSet, String[][] copies, List<String> drift) throws IOException {
    Path ownRoot = ownService.resolve(sourceSet).resolve(OWN_PACKAGE_PATH);
    Path otherRoot = otherService.resolve(sourceSet).resolve(OTHER_PACKAGE_PATH);
    for (String[] copy : copies) {
      Path own = ownRoot.resolve(ownPath(copy));
      Path other = otherRoot.resolve(otherPath(copy));
      if (!Files.exists(own) || !Files.exists(other)) {
        drift.add(
            copy[0]
                + " / "
                + copy[1]
                + ": a file is missing ("
                + (Files.exists(own) ? other : own)
                + ")");
        continue;
      }
      String left = normalized(own);
      String right = normalized(other);
      if (!left.equals(right)) {
        drift.add(
            ownPath(copy)
                + " differs from "
                + OTHER_SERVICE
                + "/"
                + otherPath(copy)
                + ", "
                + firstDifference(left, right));
      }
    }
  }

  private static String ownPath(String[] copy) {
    return THIS_IS_AUDIO_SERVICE ? copy[0] : copy[1];
  }

  private static String otherPath(String[] copy) {
    return THIS_IS_AUDIO_SERVICE ? copy[1] : copy[0];
  }

  private static Map<String, Path> byName(Path root) throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      return files
          .filter(path -> path.toString().endsWith(".java"))
          .collect(
              Collectors.toMap(path -> path.getFileName().toString(), path -> path, (a, b) -> a));
    }
  }

  /** Without the package line and the application's package name, so only real changes count. */
  private static String normalized(Path file) throws IOException {
    return Files.readString(file)
        .replace("\r\n", "\n")
        .lines()
        .filter(line -> !line.startsWith("package "))
        .map(line ->
            line.replace("org.hib6498.audio_streaming", "APP")
                .replace("org.hib6498.auth_microservice", "APP")
                .stripTrailing())
        .collect(Collectors.joining("\n"))
        .strip();
  }

  private static String firstDifference(String left, String right) {
    List<String> a = left.lines().toList();
    List<String> b = right.lines().toList();
    for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
      String x = i < a.size() ? a.get(i) : "<end of file>";
      String y = i < b.size() ? b.get(i) : "<end of file>";
      if (!x.equals(y))
        return "first difference at line "
            + (i + 1)
            + ": '"
            + x.strip()
            + "' versus '"
            + y.strip()
            + "'";
    }
    return "no line differs";
  }
}
