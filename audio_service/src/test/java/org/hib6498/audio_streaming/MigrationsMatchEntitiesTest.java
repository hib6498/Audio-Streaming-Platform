package org.hib6498.audio_streaming;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Applies every Flyway migration to a throwaway PostgreSQL and lets Hibernate validate the entity
 * mappings against the result. If a migration and an entity disagree, this fails with a message
 * saying exactly which table, column or sequence is wrong. Needs Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(
    properties = {
      "spring.jpa.hibernate.ddl-auto=validate",
      "spring.cloud.config.enabled=false",
      "spring.config.import="
    })
class MigrationsMatchEntitiesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  @Autowired Flyway flyway;

  @Test
  void all_migrations_apply_and_hibernate_accepts_the_resulting_schema() {
    // Reaching this line means the context started, i.e. Hibernate's validation passed.
    assertThat(flyway.info().applied()).hasSize(11);
    assertThat(flyway.info().pending()).isEmpty();
  }
}
