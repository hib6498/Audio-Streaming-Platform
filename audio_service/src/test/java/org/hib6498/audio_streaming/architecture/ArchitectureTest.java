package org.hib6498.audio_streaming.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.hib6498.audio_streaming.AudioStreamingApplication;
import org.hib6498.common.architecture.ArchitectureRules;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * The architecture of audio_service, enforced on the compiled classes (Phase 9). Spring Modulith
 * checks the module structure; {@link ArchitectureRules} holds the rest. A failure lists every
 * violation. If a rule matches no class at all it fails too (ArchUnit's default), so a rule cannot
 * go quiet by accident. This replaces the guard tests that read import lines.
 */
class ArchitectureTest {
  private static final String BASE = "org.hib6498.audio_streaming";
  private static JavaClasses classes;

  @BeforeAll
  static void importClasses() {
    classes =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(BASE);
  }

  @Test
  void modules_have_no_cycles_and_use_only_what_other_modules_expose() {
    ApplicationModules.of(AudioStreamingApplication.class).verify();
  }

  @Test
  void the_domain_imports_only_java_and_other_domain_packages() {
    ArchitectureRules.domainIsPure(BASE).check(classes);
  }

  @Test
  void no_module_uses_another_modules_entity_or_repository() {
    ArchitectureRules.noModuleUsesAnotherModulesData(BASE).check(classes);
  }

  @Test
  void controllers_use_no_repository_store_or_persistence_type() {
    ArchitectureRules.controllersUseNoRepositoryStoreOrJpa(BASE).check(classes);
  }

  @Test
  void transactions_are_only_in_use_case_services() {
    ArchitectureRules.transactionsOnlyInUseCases().check(classes);
  }

  @Test
  void dependencies_come_in_through_the_constructor() {
    ArchitectureRules.noFieldInjection().check(classes);
    ArchitectureRules.noAutowired().check(classes);
  }

  @Test
  void controllers_never_mention_entities() {
    ArchitectureRules.controllersNeverMentionEntities().check(classes);
  }

  @Test
  void messages_are_not_entities() {
    ArchitectureRules.messagesAreNotEntities().check(classes);
  }

  @Test
  void only_the_s3_adapter_knows_the_aws_sdk() {
    ArchitectureRules.onlyStoreS3KnowsTheAwsSdk(BASE).check(classes);
  }

  @Test
  void no_class_touches_the_local_file_system() {
    ArchitectureRules.noLocalFileSystem().check(classes);
  }
}
