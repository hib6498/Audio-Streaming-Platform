package org.hib6498.audio_streaming.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import org.hib6498.common.architecture.ArchitectureRules;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Proves the rules are not vacuous: each one is run against the classes in {@code archfixture}
 * (src/test/java/archfixture), which break it on purpose, and must name exactly the offender and
 * not the well-behaved neighbour. The fixtures live outside the application's base package so
 * Spring never scans them. The rules are shared by every service, so
 * proving them here proves them there.
 */
class ArchitectureRulesFireTest {
  private static final String BASE = "archfixture";
  private static JavaClasses fixtures;

  @BeforeAll
  static void importFixtures() {
    fixtures = new ClassFileImporter().importPackages(BASE);
  }

  private static String violationsOf(ArchRule rule) {
    List<String> details = rule.evaluate(fixtures).getFailureReport().getDetails();
    return String.join("\n", details);
  }

  @Test
  void a_domain_class_that_calls_spring_is_flagged_but_a_pure_one_and_a_package_info_are_not() {
    String violations = violationsOf(ArchitectureRules.domainIsPure(BASE));

    assertThat(violations).contains("DirtyDomain");
    assertThat(violations).doesNotContain("CleanDomain", "ExposedDomain", "package-info");
  }

  @Test
  void holding_another_modules_entity_or_repository_is_flagged_but_ones_own_is_not() {
    String violations = violationsOf(ArchitectureRules.noModuleUsesAnotherModulesData(BASE));

    assertThat(violations).contains("UsesOthersData");
    assertThat(violations).doesNotContain("OwnerSideUser");
  }

  @Test
  void a_controller_holding_a_repository_is_flagged_but_a_plain_one_is_not() {
    String violations = violationsOf(ArchitectureRules.controllersUseNoRepositoryStoreOrJpa(BASE));

    assertThat(violations).contains("RepoController");
    assertThat(violations).doesNotContain("PlainController", "EntityMentioningController");
  }

  @Test
  void a_transaction_outside_a_service_or_in_an_inbound_service_is_flagged_but_a_use_case_is_not() {
    String violations = violationsOf(ArchitectureRules.transactionsOnlyInUseCases());

    assertThat(violations).contains("TransactionalPlainClass", "InboundTransactionalService");
    assertThat(violations).doesNotContain("GoodUseCase");
  }

  @Test
  void field_injection_is_flagged_and_constructor_injection_is_not() {
    String fields = violationsOf(ArchitectureRules.noFieldInjection());
    String autowired = violationsOf(ArchitectureRules.noAutowired());

    assertThat(fields).contains("FieldInjected").doesNotContain("ConstructorInjected");
    assertThat(autowired).contains("FieldInjected").doesNotContain("ConstructorInjected");
  }

  @Test
  void a_controller_that_mentions_an_entity_is_flagged_but_a_plain_one_is_not() {
    String violations = violationsOf(ArchitectureRules.controllersNeverMentionEntities());

    assertThat(violations).contains("EntityMentioningController");
    assertThat(violations).doesNotContain("PlainController");
  }

  @Test
  void a_message_sender_that_takes_an_entity_is_flagged_but_one_that_sends_a_record_is_not() {
    String violations = violationsOf(ArchitectureRules.messagesAreNotEntities());

    assertThat(violations).contains("EntityMessageSender");
    assertThat(violations).doesNotContain("RecordMessageSender");
  }

  @Test
  void the_aws_sdk_outside_the_s3_adapter_is_flagged_but_inside_it_is_not() {
    String violations = violationsOf(ArchitectureRules.onlyStoreS3KnowsTheAwsSdk(BASE));

    assertThat(violations).contains("AwsUser");
    assertThat(violations).doesNotContain("S3Adapter");
  }

  @Test
  void using_the_local_file_system_is_flagged() {
    String violations = violationsOf(ArchitectureRules.noLocalFileSystem());

    assertThat(violations).contains("TouchesFiles");
    assertThat(violations).doesNotContain("PlainController", "GoodUseCase");
  }
}
