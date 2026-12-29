package org.hib6498.engagement.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.hib6498.common.architecture.ArchitectureRules;
import org.hib6498.engagement.EngagementApplication;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ArchitectureTest {
  private static JavaClasses classes;

  @BeforeAll
  static void importClasses() {
    classes =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("org.hib6498.engagement");
  }

  @Test
  void modules_have_no_cycles_and_use_only_what_other_modules_expose() {
    ApplicationModules.of(EngagementApplication.class).verify();
  }

  @Test
  void modules_keep_their_data_to_themselves_and_transactions_stay_in_use_cases() {
    ArchitectureRules.noModuleUsesAnotherModulesData("org.hib6498.engagement").check(classes);
    ArchitectureRules.transactionsOnlyInUseCases().check(classes);
  }

  @Test
  void dependencies_come_in_through_the_constructor() {
    ArchitectureRules.noFieldInjection().check(classes);
    ArchitectureRules.noAutowired().check(classes);
  }

  @Test
  void no_class_touches_the_local_file_system() {
    ArchitectureRules.noLocalFileSystem().check(classes);
  }
}
