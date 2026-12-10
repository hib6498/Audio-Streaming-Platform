package org.hib6498.audio_streaming;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Keeps the use-case layer where Phase 6 put it. Reads the source, like the other guards:
 *
 * <ul>
 *   <li>a controller only translates HTTP: it imports no repository, no storage and no JPA type;
 *   <li>a transaction boundary (@Transactional or a TransactionTemplate) lives only in a
 *       {@code @Service} that is a use case, never in a controller, a message listener or a
 *       mapper;
 *   <li>every dependency comes in through the constructor: no field {@code @Autowired}, no field
 *       {@code @Value}.
 * </ul>
 */
class UseCaseBoundariesTest {
  private static final Path SOURCES = Path.of("src/main/java/org/hib6498/audio_streaming");
  private static final Pattern IMPORT =
      Pattern.compile("^import\\s+(?:static\\s+)?([\\w.]+);", Pattern.MULTILINE);
  private static final Pattern TRANSACTION_BOUNDARY =
      Pattern.compile("@Transactional\\b|\\bTransactionTemplate\\b");
  private static final Pattern FIELD_VALUE =
      Pattern.compile("@Value\\(\"[^\"]*\"\\)\\s+(?:(?:private|protected|public|static|final)\\s+)+[\\w<>]+\\s+\\w+\\s*[;=]");

  @Test
  void controllers_import_no_repository_storage_or_persistence_type() throws IOException {
    List<String> offenders = new ArrayList<>();
    List<Path> controllers = sources(name -> name.endsWith("Controller.java"));
    assertThat(controllers).as("there are controllers to check").isNotEmpty();

    for (Path file : controllers) {
      Matcher matcher = IMPORT.matcher(code(file));
      while (matcher.find()) {
        String imported = matcher.group(1);
        boolean repository = imported.matches(".*\\.\\w*Repository");
        boolean storage = imported.startsWith("org.hib6498.audio_streaming.store.");
        boolean persistence = imported.startsWith("jakarta.persistence.");
        if (repository || storage || persistence) {
          offenders.add(file.getFileName() + " imports " + imported);
        }
      }
    }

    assertThat(offenders).as("a controller calls a use case, never a repository").isEmpty();
  }

  @Test
  void a_transaction_boundary_is_only_ever_in_a_service_use_case() throws IOException {
    List<String> offenders = new ArrayList<>();
    for (Path file : sources(name -> true)) {
      String source = code(file);
      if (!TRANSACTION_BOUNDARY.matcher(source).find()) continue;
      boolean service = source.contains("@Service");
      boolean inbound =
          source.contains("@RestController")
              || source.contains("@Controller")
              || source.contains("@RabbitListener")
              || source.contains("@EventListener")
              || source.contains("@Scheduled");
      if (!service || inbound) offenders.add(file.getFileName().toString());
    }

    assertThat(offenders)
        .as("transactions belong to use cases, not to controllers, listeners or mappers")
        .isEmpty();
  }

  @Test
  void every_dependency_comes_in_through_the_constructor() throws IOException {
    List<String> offenders = new ArrayList<>();
    for (Path file : sources(name -> true)) {
      String source = code(file);
      if (source.contains("@Autowired")) offenders.add(file.getFileName() + " uses @Autowired");
      if (FIELD_VALUE.matcher(source).find()) {
        offenders.add(file.getFileName() + " injects a @Value into a field");
      }
    }

    assertThat(offenders).as("constructor injection only").isEmpty();
  }

  // ---------------------------------------------------------------- helpers

  private static List<Path> sources(java.util.function.Predicate<String> byName)
      throws IOException {
    try (Stream<Path> files = Files.walk(SOURCES)) {
      return files
          .filter(path -> path.toString().endsWith(".java"))
          .filter(path -> byName.test(path.getFileName().toString()))
          .toList();
    }
  }

  /** The source without comments, so a sentence that mentions an annotation is not a use of it. */
  private static String code(Path file) throws IOException {
    return Files.readString(file)
        .replaceAll("(?s)/\\*.*?\\*/", "")
        .replaceAll("(?m)//.*$", "");
  }
}
