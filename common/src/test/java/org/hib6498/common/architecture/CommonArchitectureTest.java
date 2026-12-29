package org.hib6498.common.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CommonArchitectureTest {
  private static JavaClasses classes;

  @BeforeAll
  static void importClasses() {
    classes =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("org.hib6498.common");
  }

  @Test
  void dependencies_come_in_through_the_constructor() {
    ArchitectureRules.noFieldInjection().check(classes);
    ArchitectureRules.noAutowired().check(classes);
  }

  @Test
  void packages_have_no_cycles() {
    SlicesRuleDefinition.slices()
        .matching("org.hib6498.common.(*)..")
        .should()
        .beFreeOfCycles()
        .check(classes);
  }
}
