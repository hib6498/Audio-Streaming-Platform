package com.akash.auth_microservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Keeps the models apart (Phase 5). A database entity does one job: it is a row. It is never an
 * HTTP answer and never a message. Two rules, read from the sources, with no Spring context:
 *
 * <ol>
 *   <li>A controller does not mention an entity at all: it passes ids and request records in, and
 *       gets response records out.
 *   <li>A class that sends or receives RabbitMQ messages does not take an entity as a message: its
 *       methods are about message records (see contracts/events/README.md).
 * </ol>
 */
class ModelSeparationTest {
  private static final Path SOURCES = Path.of("src/main/java/com/akash/auth_microservice");
  private static final Pattern PARAMETER_LIST =
      Pattern.compile("\\(([^()]*)\\)\\s*(?:throws[\\w\\s,.]+)?\\s*\\{");

  @Test
  void controllers_do_not_mention_entities() throws IOException {
    Set<String> entities = entityNames();
    List<String> offenders = new ArrayList<>();
    for (Path file : javaFiles()) {
      String source = withoutComments(Files.readString(file));
      if (!source.contains("@RestController") && !source.contains("ControllerAdvice")) continue;
      for (String entity : entities) {
        if (Pattern.compile("\\b" + entity + "\\b").matcher(source).find()) {
          offenders.add(file.getFileName() + " mentions the entity " + entity);
        }
      }
    }

    assertThat(offenders)
        .as("a controller passes ids and records; the service layer turns them into rows")
        .isEmpty();
  }

  @Test
  void messages_are_not_entities() throws IOException {
    Set<String> entities = entityNames();
    List<String> offenders = new ArrayList<>();
    for (Path file : javaFiles()) {
      String source = withoutComments(Files.readString(file));
      if (!source.contains("@RabbitListener") && !source.contains("RabbitTemplate")) continue;
      Matcher matcher = PARAMETER_LIST.matcher(source);
      while (matcher.find()) {
        for (String entity : entities) {
          if (Pattern.compile("\\b" + entity + "\\b").matcher(matcher.group(1)).find()) {
            offenders.add(file.getFileName() + " takes the entity " + entity + " as a parameter");
          }
        }
      }
    }

    assertThat(offenders).as("a message is a record with a documented schema").isEmpty();
  }

  /** A word in a comment is not a use of a class. */
  private static String withoutComments(String source) {
    return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
  }

  private static Set<String> entityNames() throws IOException {
    Set<String> names = new TreeSet<>();
    for (Path file : javaFiles()) {
      if (Files.readString(file).contains("@Entity")) {
        names.add(file.getFileName().toString().replace(".java", ""));
      }
    }
    assertThat(names).as("there are entities to check against").isNotEmpty();
    return names;
  }

  private static List<Path> javaFiles() throws IOException {
    assertThat(SOURCES).as("run the tests from the service's own directory").isDirectory();
    try (Stream<Path> files = Files.walk(SOURCES)) {
      return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
    }
  }
}
