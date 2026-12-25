package org.hib6498.auth_microservice.refreshToken;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import org.hib6498.auth_microservice.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Runs the refresh-token statements against a real PostgreSQL. Needs Docker. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class RefreshTokenQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Autowired TestEntityManager em;
  @Autowired RefreshTokenRepository repository;

  private User user() {
    return em.persist(
        new User()
            .setUsername("ada")
            .setEmail("ada@example.com")
            .setDisplayName("Ada")
            .setPassword("x"));
  }

  private void token(String hash, User user, Instant expiresAt, boolean revoked) {
    em.persist(
        new RefreshToken()
            .setTokenHash(hash)
            .setUserId(user.getUserId())
            .setExpiresAt(Timestamp.from(expiresAt))
            .setCreatedAt(Timestamp.from(NOW.minusSeconds(60)))
            .setRevoked(revoked));
    em.flush();
  }

  @Test
  void a_token_can_be_used_up_exactly_once() {
    token("h1", user(), NOW.plusSeconds(3600), false);

    int first = repository.consume("h1", Timestamp.from(NOW));
    int second = repository.consume("h1", Timestamp.from(NOW));

    assertThat(first).isEqualTo(1);
    assertThat(second).isZero();
  }

  @Test
  void an_expired_token_cannot_be_used_and_the_expiry_second_itself_is_expired() {
    User user = user();
    token("old", user, NOW.minusSeconds(1), false);
    token("edge", user, NOW, false);

    assertThat(repository.consume("old", Timestamp.from(NOW))).isZero();
    assertThat(repository.consume("edge", Timestamp.from(NOW))).isZero();
  }

  @Test
  void a_revoked_or_unknown_token_cannot_be_used() {
    token("revoked", user(), NOW.plusSeconds(3600), true);

    assertThat(repository.consume("revoked", Timestamp.from(NOW))).isZero();
    assertThat(repository.consume("never-issued", Timestamp.from(NOW))).isZero();
  }

  @Test
  void cleanup_removes_expired_and_used_tokens_and_keeps_the_valid_ones() {
    User user = user();
    token("expired", user, NOW.minusSeconds(10), false);
    token("used", user, NOW.plusSeconds(3600), true);
    token("valid", user, NOW.plusSeconds(3600), false);

    int removed = repository.deleteUnusable(Timestamp.from(NOW));
    em.clear();

    assertThat(removed).isEqualTo(2);
    assertThat(repository.findAll())
        .extracting(RefreshToken::getTokenHash)
        .containsExactly("valid");
  }
}
