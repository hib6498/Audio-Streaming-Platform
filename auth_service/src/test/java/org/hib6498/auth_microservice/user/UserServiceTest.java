package org.hib6498.auth_microservice.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

/** What the rest of auth_service may ask the user module: records, never the entity. */
class UserServiceTest {

  private final UserRepository repository = mock(UserRepository.class);
  private final UserService service = new UserService(repository);

  private static User ada() {
    return new User()
        .setUserId(7L)
        .setUsername("ada77")
        .setEmail("ada@example.com")
        .setDisplayName("Ada")
        .setPassword("$2a$hash");
  }

  @Test
  void a_login_is_checked_against_a_copy_that_is_not_the_entity() {
    when(repository.findByUsernameOrEmail("ada77", "ada77")).thenReturn(Optional.of(ada()));

    UserDetails details = service.loadUserByUsername("  ada77 ");

    assertThat(details).isInstanceOf(AccountDetails.class);
    assertThat(((AccountDetails) details).userId()).isEqualTo(7L);
    assertThat(details.getUsername()).isEqualTo("ada77");
    assertThat(details.getPassword()).isEqualTo("$2a$hash");
    assertThat(details.getAuthorities()).isEmpty();
  }

  @Test
  void an_email_is_looked_up_lower_cased() {
    when(repository.findByUsernameOrEmail("Ada@Example.com", "ada@example.com"))
        .thenReturn(Optional.of(ada()));

    assertThat(service.loadUserByUsername("Ada@Example.com").getUsername()).isEqualTo("ada77");
  }

  @Test
  void an_unknown_login_is_not_found() {
    when(repository.findByUsernameOrEmail("nobody", "nobody")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.loadUserByUsername("nobody"))
        .isInstanceOf(UsernameNotFoundException.class);
  }

  @Test
  void the_account_details_never_print_the_password_hash() {
    assertThat(new AccountDetails(7L, "ada77", "$2a$hash").toString()).doesNotContain("hash");
    assertThat(ada().toString()).doesNotContain("hash").doesNotContain("ada@example.com");
  }

  @Test
  void a_user_is_loaded_as_an_account_without_the_password() {
    when(repository.findById(7L)).thenReturn(Optional.of(ada()));

    UserAccount account = service.loadUserById(7L);

    assertThat(account).isEqualTo(new UserAccount(7L, "ada77", "ada@example.com", "Ada"));
    assertThat(account.toString()).doesNotContain("hash");
  }

  @Test
  void an_unknown_user_id_is_user_not_found() {
    when(repository.findById(7L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.loadUserById(7L))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
  }

  @Test
  void existence_is_asked_of_the_repository() {
    when(repository.existsById(7L)).thenReturn(true);
    when(repository.existsById(8L)).thenReturn(false);

    assertThat(service.exists(7L)).isTrue();
    assertThat(service.exists(8L)).isFalse();
  }

  @Test
  void a_lookup_returns_the_accounts_found_and_the_ids_that_were_not() {
    when(repository.findAllById(List.of(7L, 8L))).thenReturn(List.of(ada()));

    UserLookupResult result = service.loadUsersByIds(List.of(7L, 8L));

    assertThat(result.users()).extracting(UserAccount::userId).containsExactly(7L);
    assertThat(result.remaining()).containsExactly(8L);
  }

  private static User user(long id) {
    return new User()
        .setUserId(id)
        .setUsername("u" + id)
        .setEmail("u" + id + "@example.com")
        .setDisplayName("User " + id)
        .setPassword("x");
  }

  @Test
  void a_full_page_with_more_behind_it_points_at_the_next_one() {
    // asked for limit + 1 rows: the extra one only proves there is more
    when(repository.findByUserIdGreaterThanOrderByUserIdAsc(5L, PageRequest.of(0, 3)))
        .thenReturn(List.of(user(6), user(7), user(8)));

    UserPage page = service.loadUsersPage(5L, 2);

    assertThat(page.users()).extracting(UserAccount::userId).containsExactly(6L, 7L);
    assertThat(page.nextAfterId()).isEqualTo(7L);
    verify(repository).findByUserIdGreaterThanOrderByUserIdAsc(5L, PageRequest.of(0, 3));
  }

  @Test
  void a_page_that_is_exactly_full_with_nothing_behind_it_is_the_last() {
    when(repository.findByUserIdGreaterThanOrderByUserIdAsc(5L, PageRequest.of(0, 3)))
        .thenReturn(List.of(user(6), user(7)));

    UserPage page = service.loadUsersPage(5L, 2);

    assertThat(page.users()).hasSize(2);
    assertThat(page.nextAfterId()).isNull();
  }

  @Test
  void past_the_last_user_the_page_is_empty() {
    when(repository.findByUserIdGreaterThanOrderByUserIdAsc(99L, PageRequest.of(0, 101)))
        .thenReturn(List.of());

    UserPage page = service.loadUsersPage(99L, 100);

    assertThat(page.users()).isEmpty();
    assertThat(page.nextAfterId()).isNull();
  }

  @Test
  void a_page_never_carries_the_password_or_the_email_of_the_entity() {
    when(repository.findByUserIdGreaterThanOrderByUserIdAsc(0L, PageRequest.of(0, 2)))
        .thenReturn(List.of(user(1)));

    UserPage page = service.loadUsersPage(0L, 1);

    assertThat(page.toString()).doesNotContain("password");
    assertThat(page.users().get(0)).isInstanceOf(UserAccount.class);
  }
}
