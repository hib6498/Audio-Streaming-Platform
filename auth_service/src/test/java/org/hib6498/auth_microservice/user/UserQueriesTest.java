package org.hib6498.auth_microservice.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the user queries and the schema's own rules against a real PostgreSQL. The constraint names
 * matter: AuthService reads them to tell USERNAME_TAKEN from EMAIL_TAKEN. Needs Docker.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class UserQueriesTest {

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18.4-bookworm");

  @Autowired TestEntityManager em;
  @Autowired UserRepository userRepository;
  @Autowired ProfileRepository profileRepository;

  private static User user(String username, String email) {
    return new User().setUsername(username).setEmail(email).setDisplayName("Name").setPassword("x");
  }

  @Test
  void a_duplicate_username_is_refused_by_a_constraint_named_for_it() {
    userRepository.saveAndFlush(user("ada", "ada@example.com"));

    assertThatThrownBy(() -> userRepository.saveAndFlush(user("ada", "other@example.com")))
        .isInstanceOf(DataIntegrityViolationException.class)
        .satisfies(e ->
            assertThat(((DataIntegrityViolationException) e).getMostSpecificCause().getMessage())
                .contains("uq_users_username"));
  }

  @Test
  void a_duplicate_email_is_refused_by_a_constraint_named_for_it() {
    userRepository.saveAndFlush(user("ada", "ada@example.com"));

    assertThatThrownBy(() -> userRepository.saveAndFlush(user("other", "ada@example.com")))
        .isInstanceOf(DataIntegrityViolationException.class)
        .satisfies(e ->
            assertThat(((DataIntegrityViolationException) e).getMostSpecificCause().getMessage())
                .contains("uq_users_email"));
  }

  @Test
  void an_email_with_capitals_cannot_be_stored_at_all() {
    assertThatThrownBy(() -> userRepository.saveAndFlush(user("ada", "Ada@Example.com")))
        .isInstanceOf(DataIntegrityViolationException.class)
        .satisfies(e ->
            assertThat(((DataIntegrityViolationException) e).getMostSpecificCause().getMessage())
                .contains("ck_users_email_lower"));
  }

  @Test
  void a_user_is_found_by_username_or_by_email() {
    userRepository.saveAndFlush(user("ada", "ada@example.com"));

    assertThat(userRepository.findByUsernameOrEmail("ada", "ada")).isPresent();
    assertThat(userRepository.findByUsernameOrEmail("ada@example.com", "ada@example.com"))
        .isPresent();
    assertThat(userRepository.findByUsernameOrEmail("nobody", "nobody")).isEmpty();
  }

  @Test
  void existence_checks_and_batch_lookup() {
    User ada = userRepository.saveAndFlush(user("ada", "ada@example.com"));
    User bo = userRepository.saveAndFlush(user("bo", "bo@example.com"));

    assertThat(userRepository.existsByUsername("ada")).isTrue();
    assertThat(userRepository.existsByUsername("zed")).isFalse();
    assertThat(userRepository.existsByEmail("bo@example.com")).isTrue();
    assertThat(userRepository.findAllByUserIdIn(List.of(ada.getUserId(), bo.getUserId(), 999_999L)))
        .extracting(User::getUsername)
        .containsExactlyInAnyOrder("ada", "bo");
  }

  @Test
  void a_profile_shares_its_users_id_and_goes_when_the_user_goes() {
    User ada = userRepository.saveAndFlush(user("ada", "ada@example.com"));
    profileRepository.saveAndFlush(new Profile().setUser(ada).setDescription("Hi"));
    em.clear();

    assertThat(profileRepository.findById(ada.getUserId()).orElseThrow().getDescription())
        .isEqualTo("Hi");

    em.getEntityManager()
        .createNativeQuery("DELETE FROM users WHERE user_id = :id")
        .setParameter("id", ada.getUserId())
        .executeUpdate();
    em.clear();

    assertThat(profileRepository.findById(ada.getUserId())).isEmpty();
  }

  @Test
  void users_are_paged_by_id_after_a_given_id() {
    User first = userRepository.saveAndFlush(user("page_a", "page_a@example.com"));
    User second = userRepository.saveAndFlush(user("page_b", "page_b@example.com"));
    User third = userRepository.saveAndFlush(user("page_c", "page_c@example.com"));

    List<User> fromStart =
        userRepository.findByUserIdGreaterThanOrderByUserIdAsc(
            first.getUserId() - 1, PageRequest.of(0, 2));
    List<User> afterSecond =
        userRepository.findByUserIdGreaterThanOrderByUserIdAsc(
            second.getUserId(), PageRequest.of(0, 10));
    List<User> pastTheEnd =
        userRepository.findByUserIdGreaterThanOrderByUserIdAsc(
            third.getUserId(), PageRequest.of(0, 10));

    assertThat(fromStart).extracting(User::getUsername).containsExactly("page_a", "page_b");
    assertThat(afterSecond).extracting(User::getUsername).containsExactly("page_c");
    assertThat(pastTheEnd).isEmpty();
  }
}
