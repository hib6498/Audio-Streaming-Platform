package com.akash.auth_microservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Keeps the module structure honest (Phase 3). A module is a top-level package. Two rules, both
 * read straight from the import statements of the main code, with no Spring context and no
 * Docker:
 *
 * <ol>
 *   <li>No cycles: if A uses B, B (directly or through others) must not use A.
 *   <li>Nobody imports another module's entity or repository. A module hands out ids and its own
 *       small result types; the rows and the queries stay inside it.
 * </ol>
 *
 * scripts/package_deps.py draws the same graph. Phase 9 replaces this with a proper module tool.
 */
class ModuleBoundariesTest {
  private static final Path SOURCES = Path.of("src/main/java/com/akash/auth_microservice");
  /**
   * auth_service's account is the security principal and the shape of the internal lookup, so
   * these two classes still import the User entity. Phase 5 introduces a principal type of its
   * own and removes both lines; nothing may be added here.
   */
  private static final Set<String> ALLOWED_FOR_NOW =
      Set.of(
          "UserJWTFilter.java imports user.User", "InternalController.java imports user.User");

  private static final Pattern IMPORT =
      Pattern.compile(
          "^import\\s+(?:static\\s+)?com\\.akash\\.auth_microservice\\.(\\w+)\\.([\\w.]+);",
          Pattern.MULTILINE);

  @Test
  void no_module_depends_on_itself_through_others() throws IOException {
    Map<String, Set<String>> graph = dependencyGraph();

    assertThat(cycles(graph))
        .as("groups of modules that depend on each other, directly or indirectly: %s", graph)
        .isEmpty();
  }

  @Test
  void no_module_imports_another_modules_entity_or_repository() throws IOException {
    Set<String> entities = entityNames();
    List<String> offenders = new ArrayList<>();
    for (Path file : javaFiles()) {
      String module = moduleOf(file);
      Matcher matcher = IMPORT.matcher(Files.readString(file));
      while (matcher.find()) {
        String targetModule = matcher.group(1);
        String className = firstClassName(matcher.group(2));
        boolean data = entities.contains(className) || className.endsWith("Repository");
        String import_ = file.getFileName() + " imports " + targetModule + "." + className;
        if (!targetModule.equals(module) && data && !ALLOWED_FOR_NOW.contains(import_)) {
          offenders.add(import_ + " (from " + module + ")");
        }
      }
    }

    assertThat(offenders)
        .as("hold the other module's data by id and ask its service instead")
        .isEmpty();
  }

  /** Every exception to the second rule is listed here, so it cannot grow unnoticed. */
  @Test
  void the_known_exceptions_are_still_needed() throws IOException {
    Set<String> found = new TreeSet<>();
    Set<String> entities = entityNames();
    for (Path file : javaFiles()) {
      Matcher matcher = IMPORT.matcher(Files.readString(file));
      while (matcher.find()) {
        String className = firstClassName(matcher.group(2));
        if (entities.contains(className) || className.endsWith("Repository")) {
          found.add(file.getFileName() + " imports " + matcher.group(1) + "." + className);
        }
      }
    }

    assertThat(found).as("an exception that is no longer needed must be removed").containsAll(ALLOWED_FOR_NOW);
  }

  // ---------------------------------------------------------------- the graph

  private static Map<String, Set<String>> dependencyGraph() throws IOException {
    Set<String> modules = new TreeSet<>();
    for (Path file : javaFiles()) modules.add(moduleOf(file));

    Map<String, Set<String>> graph = new TreeMap<>();
    modules.forEach(module -> graph.put(module, new TreeSet<>()));
    for (Path file : javaFiles()) {
      String module = moduleOf(file);
      Matcher matcher = IMPORT.matcher(Files.readString(file));
      while (matcher.find()) {
        String target = matcher.group(1);
        if (!target.equals(module) && modules.contains(target)) graph.get(module).add(target);
      }
    }
    return graph;
  }

  /** Strongly connected groups of more than one module (Tarjan's algorithm). */
  private static List<List<String>> cycles(Map<String, Set<String>> graph) {
    Map<String, Integer> index = new HashMap<>();
    Map<String, Integer> low = new HashMap<>();
    List<String> stack = new ArrayList<>();
    Set<String> onStack = new HashSet<>();
    List<List<String>> groups = new ArrayList<>();
    int[] counter = {0};
    for (String module : graph.keySet()) {
      if (!index.containsKey(module)) visit(module, graph, index, low, stack, onStack, groups, counter);
    }
    return groups;
  }

  private static void visit(
      String module,
      Map<String, Set<String>> graph,
      Map<String, Integer> index,
      Map<String, Integer> low,
      List<String> stack,
      Set<String> onStack,
      List<List<String>> groups,
      int[] counter) {
    index.put(module, counter[0]);
    low.put(module, counter[0]);
    counter[0]++;
    stack.add(module);
    onStack.add(module);

    for (String next : graph.get(module)) {
      if (!index.containsKey(next)) {
        visit(next, graph, index, low, stack, onStack, groups, counter);
        low.put(module, Math.min(low.get(module), low.get(next)));
      } else if (onStack.contains(next)) {
        low.put(module, Math.min(low.get(module), index.get(next)));
      }
    }

    if (low.get(module).equals(index.get(module))) {
      List<String> group = new ArrayList<>();
      String member;
      do {
        member = stack.remove(stack.size() - 1);
        onStack.remove(member);
        group.add(member);
      } while (!member.equals(module));
      if (group.size() > 1) {
        Collections.sort(group);
        groups.add(group);
      }
    }
  }

  // ---------------------------------------------------------------- reading the sources

  private static List<Path> javaFiles() throws IOException {
    assertThat(SOURCES).as("run the tests from the service's own directory").isDirectory();
    try (Stream<Path> files = Files.walk(SOURCES)) {
      return files
          .filter(path -> path.toString().endsWith(".java"))
          .filter(path -> SOURCES.relativize(path).getNameCount() > 1) // not the application class
          .sorted(Comparator.comparing(Path::toString))
          .toList();
    } catch (UncheckedIOException e) {
      throw e.getCause();
    }
  }

  /** The simple names of every class annotated with @Entity. */
  private static Set<String> entityNames() throws IOException {
    Set<String> names = new TreeSet<>();
    for (Path file : javaFiles()) {
      if (Files.readString(file).contains("@Entity")) {
        names.add(file.getFileName().toString().replace(".java", ""));
      }
    }
    return names;
  }

  private static String moduleOf(Path file) {
    return SOURCES.relativize(file).getName(0).toString();
  }

  /** "ApiExceptionHandler.FieldIssue" is about ApiExceptionHandler. */
  private static String firstClassName(String importedName) {
    for (String part : importedName.split("\\.")) {
      if (!part.isEmpty() && Character.isUpperCase(part.charAt(0))) return part;
    }
    return importedName;
  }
}
