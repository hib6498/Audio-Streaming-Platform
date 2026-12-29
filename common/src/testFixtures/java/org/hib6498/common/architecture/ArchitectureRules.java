package org.hib6498.common.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.util.function.Predicate;

/**
 * The architecture rules every service is held to. A module is the first package level under a
 * service's base package ({@code base}). The rules are proven to fire by
 * {@code ArchitectureRulesFireTest} in audio_service, which runs them against classes that break them
 * on purpose.
 *
 * <p>Spring Modulith checks the module structure itself (cycles, access to another module's
 * internals); these are the rules it does not have.
 */
public final class ArchitectureRules {
  public static final String ENTITY = "jakarta.persistence.Entity";
  private static final String PACKAGE_INFO = "package-info";

  private ArchitectureRules() {}

  /**
   * A class in a domain package imports only the Java standard library and other domain packages:
   * no Spring, JPA, Lombok, Jackson or AWS, so the rules can run, and be tested, without them. The
   * one exception is the {@code package-info} that exposes a domain package to other modules.
   */
  public static ArchRule domainIsPure(String base) {
    return ArchRuleDefinition.noClasses()
        .that()
        .resideInAPackage("..domain..")
        .and()
        .haveSimpleNameNotEndingWith(PACKAGE_INFO)
        .should()
        .dependOnClassesThat(outsideTheDomain(base))
        .because("the domain must not need a framework to run or to be tested");
  }

  /** A module hands out ids and its own result types; its rows and queries stay inside it. */
  public static ArchRule noModuleUsesAnotherModulesData(String base) {
    return ArchRuleDefinition.classes()
        .should(notUseAnotherModulesData(base))
        .because("hold the other module's data by id and ask its service instead");
  }

  public static ArchRule controllersUseNoRepositoryStoreOrJpa(String base) {
    return ArchRuleDefinition.classes()
        .that()
        .haveSimpleNameEndingWith("Controller")
        .should(
            notDependOn(
                "a repository, the store or JPA",
                target ->
                    target.getSimpleName().endsWith("Repository")
                        || target.getPackageName().startsWith(base + ".store")
                        || target.getPackageName().startsWith("jakarta.persistence")))
        .because("a controller translates HTTP and calls a use case");
  }

  /**
   * A transaction ({@code @Transactional} or a {@code TransactionTemplate}) belongs in a
   * {@code @Service} use case: never in a controller, a mapper, or a class with a message listener,
   * event listener or scheduled method.
   */
  public static ArchRule transactionsOnlyInUseCases() {
    return ArchRuleDefinition.classes()
        .should(keepTransactionsInUseCases())
        .because("transactions belong to use cases, not to controllers, listeners or mappers");
  }

  public static ArchRule noFieldInjection() {
    return GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
  }

  public static ArchRule noAutowired() {
    return ArchRuleDefinition.noClasses()
        .should()
        .dependOnClassesThat()
        .haveFullyQualifiedName("org.springframework.beans.factory.annotation.Autowired")
        .because("every dependency comes in through the constructor");
  }

  /** A controller passes ids and request records in and gets response records out. */
  public static ArchRule controllersNeverMentionEntities() {
    return ArchRuleDefinition.noClasses()
        .that()
        .areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
        .or()
        .areAnnotatedWith("org.springframework.web.bind.annotation.RestControllerAdvice")
        .or()
        .areAnnotatedWith("org.springframework.web.bind.annotation.ControllerAdvice")
        .should()
        .dependOnClassesThat()
        .areAnnotatedWith(ENTITY)
        .because("an entity is a row, never an HTTP answer");
  }

  /** A class that sends or receives RabbitMQ messages takes message records, not entities. */
  public static ArchRule messagesAreNotEntities() {
    return ArchRuleDefinition.classes()
        .should(takeNoEntityWhenMessaging())
        .because("a message is a record with a documented schema (contracts/events)");
  }

  public static ArchRule onlyStoreS3KnowsTheAwsSdk(String base) {
    return ArchRuleDefinition.noClasses()
        .that()
        .resideOutsideOfPackage(base + ".store.s3..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("software.amazon.awssdk..")
        .because("only the storage adapter knows which object store is behind the port");
  }

  public static ArchRule noLocalFileSystem() {
    return ArchRuleDefinition.classes() // was noClasses()
        .should(
            notDependOn(
                "the local file system",
                target ->
                    target.getName().startsWith("java.io.File")
                        || target.getPackageName().startsWith("java.nio.file")
                        || target
                            .getName()
                            .equals("org.springframework.core.io.FileSystemResource")))
        .because("the service is stateless: user content goes through the storage port");
  }

  // ---------------------------------------------------------------- building blocks

  /** A module is the first package level under the base package; the base package itself is "". */
  private static String moduleOf(String base, JavaClass javaClass) {
    String name = javaClass.getPackageName();
    if (!name.startsWith(base + ".")) return "";
    return name.substring(base.length() + 1).split("\\.")[0];
  }

  private static DescribedPredicate<JavaClass> outsideTheDomain(String base) {
    return DescribedPredicate.describe(
        "are neither java.* nor in a domain package",
        target -> {
          String pkg = target.getPackageName();
          boolean java = pkg.equals("java") || pkg.startsWith("java.");
          boolean domain = pkg.startsWith(base + ".") && (pkg + ".").contains(".domain.");
          boolean primitive = pkg.isEmpty(); // int, boolean, ...
          return !(java || domain || primitive);
        });
  }

  private static ArchCondition<JavaClass> notUseAnotherModulesData(String base) {
    return new ArchCondition<>("not use an entity or repository that belongs to another module") {
      @Override
      public void check(JavaClass origin, ConditionEvents events) {
        String module = moduleOf(base, origin);
        for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
          JavaClass target = dependency.getTargetClass();
          String targetModule = moduleOf(base, target);
          boolean data =
              target.isAnnotatedWith(ENTITY) || target.getSimpleName().endsWith("Repository");
          if (!targetModule.isEmpty() && !targetModule.equals(module) && data) {
            events.add(SimpleConditionEvent.violated(origin, dependency.getDescription()));
          }
        }
      }
    };
  }

  private static ArchCondition<JavaClass> notDependOn(String what, Predicate<JavaClass> forbidden) {
    return new ArchCondition<>("not depend on " + what) {
      @Override
      public void check(JavaClass origin, ConditionEvents events) {
        for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
          if (forbidden.test(dependency.getTargetClass())) {
            events.add(SimpleConditionEvent.violated(origin, dependency.getDescription()));
          }
        }
      }
    };
  }

  private static ArchCondition<JavaClass> keepTransactionsInUseCases() {
    return new ArchCondition<>(
        "keep transaction boundaries in @Service use cases that are not inbound") {
      @Override
      public void check(JavaClass origin, ConditionEvents events) {
        if (!usesTransactionBoundary(origin)) return;
        boolean service = origin.isAnnotatedWith("org.springframework.stereotype.Service");
        if (!service || isInbound(origin)) {
          events.add(
              SimpleConditionEvent.violated(
                  origin,
                  origin.getName()
                      + " has a transaction boundary but is "
                      + (service ? "also an inbound adapter" : "not a @Service")));
        }
      }
    };
  }

  private static boolean usesTransactionBoundary(JavaClass javaClass) {
    String transactional = "org.springframework.transaction.annotation.Transactional";
    if (javaClass.isAnnotatedWith(transactional)) return true;
    for (JavaMethod method : javaClass.getMethods()) {
      if (method.isAnnotatedWith(transactional)) return true;
    }
    return javaClass.getDirectDependenciesFromSelf().stream()
        .anyMatch(dependency ->
            dependency
                .getTargetClass()
                .getName()
                .equals("org.springframework.transaction.support.TransactionTemplate"));
  }

  private static boolean isInbound(JavaClass javaClass) {
    if (javaClass.isAnnotatedWith("org.springframework.web.bind.annotation.RestController")
        || javaClass.isAnnotatedWith("org.springframework.stereotype.Controller")) {
      return true;
    }
    for (JavaMethod method : javaClass.getMethods()) {
      if (method.isAnnotatedWith("org.springframework.amqp.rabbit.annotation.RabbitListener")
          || method.isAnnotatedWith("org.springframework.context.event.EventListener")
          || method.isAnnotatedWith("org.springframework.scheduling.annotation.Scheduled")) {
        return true;
      }
    }
    return false;
  }

  private static ArchCondition<JavaClass> takeNoEntityWhenMessaging() {
    return new ArchCondition<>(
        "not take an entity as a parameter when it sends or receives messages") {
      @Override
      public void check(JavaClass origin, ConditionEvents events) {
        if (!isMessaging(origin)) return;
        for (JavaMethod method : origin.getMethods()) {
          for (JavaClass parameter : method.getRawParameterTypes()) {
            if (parameter.isAnnotatedWith(ENTITY)) {
              events.add(
                  SimpleConditionEvent.violated(
                      origin, method.getFullName() + " takes the entity " + parameter.getName()));
            }
          }
        }
      }
    };
  }

  private static boolean isMessaging(JavaClass javaClass) {
    boolean sends =
        javaClass.getDirectDependenciesFromSelf().stream()
            .anyMatch(dependency ->
                dependency
                    .getTargetClass()
                    .getName()
                    .equals("org.springframework.amqp.rabbit.core.RabbitTemplate"));
    boolean receives =
        javaClass.getMethods().stream()
            .anyMatch(method ->
                method.isAnnotatedWith(
                    "org.springframework.amqp.rabbit.annotation.RabbitListener"));
    return sends || receives;
  }
}
