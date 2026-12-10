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
 * Keeps the domain pure (Phase 4): a class in a {@code domain} package may import only the Java
 * standard library and other domain packages of this application. No Spring, no JPA, no Lombok, no
 * Jackson, no AWS: the rules must run, and be tested, without any of them.
 */
class DomainPurityTest {
  private static final Path SOURCES = Path.of("src/main/java/org/hib6498/audio_streaming");
  private static final Pattern IMPORT = Pattern.compile("^import\\s+(?:static\\s+)?([\\w.]+);", Pattern.MULTILINE);

  @Test
  void domain_classes_import_only_java_and_other_domain_packages() throws IOException {
    List<String> offenders = new ArrayList<>();
    List<Path> domainFiles = domainFiles();
    assertThat(domainFiles).as("there are domain classes to check").isNotEmpty();

    for (Path file : domainFiles) {
      Matcher matcher = IMPORT.matcher(Files.readString(file));
      while (matcher.find()) {
        String imported = matcher.group(1);
        if (!allowed(imported)) offenders.add(file.getFileName() + " imports " + imported);
      }
    }

    assertThat(offenders).as("keep frameworks and other layers out of the domain").isEmpty();
  }

  private static boolean allowed(String imported) {
    if (imported.startsWith("java.")) return true;
    String own = "org.hib6498.audio_streaming.";
    if (!imported.startsWith(own)) return false;
    // another domain package: the shared one, or a module's own domain package
    String rest = imported.substring(own.length());
    return rest.startsWith("domain.") || rest.contains(".domain.");
  }

  /** The shared {@code domain} package and every {@code <module>/domain} package. */
  private static List<Path> domainFiles() throws IOException {
    try (Stream<Path> files = Files.walk(SOURCES)) {
      return files
          .filter(path -> path.toString().endsWith(".java"))
          .filter(
              path -> {
                Path relative = SOURCES.relativize(path);
                for (int i = 0; i < relative.getNameCount() - 1; i++) {
                  if (relative.getName(i).toString().equals("domain")) return true;
                }
                return false;
              })
          .sorted()
          .toList();
    }
  }
}
