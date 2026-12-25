package org.hib6498.auth_microservice.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import org.hib6498.auth_microservice.exceptions.ApiException;
import org.hib6498.auth_microservice.exceptions.ErrorCode;
import org.hib6498.auth_microservice.exceptions.ValidationFailedException;
import org.hib6498.auth_microservice.outbox.OutboxWriter;
import org.hib6498.auth_microservice.rabbitmq.RabbitMQConfig;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService.IssuedRefreshToken;
import org.hib6498.auth_microservice.refreshToken.RefreshTokenService.Rotation;
import org.hib6498.auth_microservice.user.AuthService.Session;
import org.hib6498.auth_microservice.utils.AuthMetrics;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.auth_microservice.utils.JWTUtils.AccessToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Registration rules, login, refresh and logout. Entities never go through assertThat (toString).
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Mock UserRepository userRepository;
  @Mock ProfileRepository profileRepository;
  @Mock PasswordEncoder passwordEncoder;
  @Mock AuthenticationManager authenticationManager;
  @Mock JWTUtils jwtUtils;
  @Mock RefreshTokenService refreshTokenService;
  @Mock OutboxWriter outbox;

  SimpleMeterRegistry meters = new SimpleMeterRegistry();
  AuthService service;

  @BeforeEach
  void setUp() {
    service =
        new AuthService(
            userRepository,
            profileRepository,
            passwordEncoder,
            authenticationManager,
            jwtUtils,
            refreshTokenService,
            outbox,
            new AuthMetrics(meters));
  }

  private void saveAssignsId() {
    when(passwordEncoder.encode("correct horse")).thenReturn("hashed");
    when(userRepository.saveAndFlush(any()))
        .thenAnswer(call -> {
          User user = call.getArgument(0);
          // the database sets the id and the creation time when the row is written
          return user.setUserId(7L).setCreatedAt(java.sql.Timestamp.from(NOW));
        });
  }

  private void stubUserSave() {
    when(userRepository.saveAndFlush(any()))
        .thenAnswer(call -> {
          User user = call.getArgument(0);
          // the database sets the id and the creation time when the row is written
          return user.setUserId(7L).setCreatedAt(java.sql.Timestamp.from(NOW));
        });
  }

  private void stubPasswordEncoding(String password) {
    when(passwordEncoder.encode(password)).thenReturn("hashed");
  }

  private static ApiException apiFailure(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      return e;
    }
    throw new AssertionError("expected an ApiException");
  }

  // ---------------------------------------------------------------- register

  @Test
  void registering_stores_a_hashed_password_a_lower_cased_email_and_a_profile() {
    stubUserSave();
    stubPasswordEncoding("correct horse");

    RegisteredUser created =
        service.register("  ada  ", " Ada@Example.COM ", "correct horse", "  Ada L  ");

    ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
    verify(userRepository).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getUsername()).isEqualTo("ada");
    assertThat(saved.getValue().getEmail()).isEqualTo("ada@example.com");
    assertThat(saved.getValue().getDisplayName()).isEqualTo("Ada L");
    assertThat(saved.getValue().getPassword()).isEqualTo("hashed");
    assertThat(created.userId()).isEqualTo(7L);
    assertThat(created.username()).isEqualTo("ada");
    assertThat(created.displayName()).isEqualTo("Ada L");
    verify(profileRepository).save(any(Profile.class));
  }

  @Test
  void registering_tells_audio_service_without_a_profile_picture_path() {
    saveAssignsId();

    service.register("ada", "ada@example.com", "correct horse", "Ada");

    verify(outbox)
        .enqueue(
            RabbitMQConfig.EXCHANGE,
            RabbitMQConfig.ROUTING_KEY,
            new UserProfileChanged(1, 7L, "ada", "Ada"));
  }

  @Test
  void if_the_event_cannot_be_stored_the_registration_fails_with_it() {
    saveAssignsId();
    doThrow(new IllegalStateException("database error")).when(outbox).enqueue(any(), any(), any());

    assertThatThrownBy(() -> service.register("ada", "ada@example.com", "correct horse", "Ada"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void every_invalid_field_is_reported_at_once_and_nothing_is_saved() {
    assertThatThrownBy(() -> service.register("a!", "not-an-email", "short", "  "))
        .isInstanceOfSatisfying(
            ValidationFailedException.class,
            e ->
                assertThat(e.getErrors())
                    .extracting(issue -> issue.field())
                    .containsExactly("username", "email", "password", "displayName"));

    verifyNoInteractions(userRepository, profileRepository, outbox);
  }

  @Test
  void missing_fields_are_422_not_a_crash() {
    assertThatThrownBy(() -> service.register(null, null, null, null))
        .isInstanceOfSatisfying(
            ValidationFailedException.class, e -> assertThat(e.getErrors()).hasSize(4));
  }

  @Test
  void the_limits_are_inclusive() {
    stubUserSave();
    stubPasswordEncoding("p".repeat(128));
    when(passwordEncoder.encode("p".repeat(128))).thenReturn("hashed");

    service.register(
        "u".repeat(30), "a@" + "b".repeat(251) + ".c", "p".repeat(128), "d".repeat(50));

    verify(userRepository).saveAndFlush(any());
  }

  @Test
  void a_taken_username_is_409_username_taken() {
    when(userRepository.existsByUsername("ada")).thenReturn(true);

    assertThat(
            apiFailure(() -> service.register("ada", "ada@example.com", "correct horse", "Ada"))
                .getCode())
        .isEqualTo(ErrorCode.USERNAME_TAKEN);
    verify(userRepository, never()).saveAndFlush(any());
  }

  @Test
  void a_taken_email_is_409_email_taken_whatever_its_case() {
    when(userRepository.existsByEmail("ada@example.com")).thenReturn(true);

    assertThat(
            apiFailure(() -> service.register("ada", "ADA@example.com", "correct horse", "Ada"))
                .getCode())
        .isEqualTo(ErrorCode.EMAIL_TAKEN);
  }

  @Test
  void losing_the_race_to_the_same_name_is_still_a_clean_409() {
    when(passwordEncoder.encode(any())).thenReturn("hashed");
    when(userRepository.saveAndFlush(any()))
        .thenThrow(
            new DataIntegrityViolationException(
                "x",
                new RuntimeException(
                    "duplicate key value violates unique constraint \"uq_users_email\"")));

    assertThat(
            apiFailure(() -> service.register("ada", "ada@example.com", "correct horse", "Ada"))
                .getCode())
        .isEqualTo(ErrorCode.EMAIL_TAKEN);
  }

  @Test
  void a_different_integrity_failure_is_not_disguised() {
    when(passwordEncoder.encode(any())).thenReturn("hashed");
    when(userRepository.saveAndFlush(any()))
        .thenThrow(
            new DataIntegrityViolationException("x", new RuntimeException("some other rule")));

    assertThatThrownBy(() -> service.register("ada", "ada@example.com", "correct horse", "Ada"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // ---------------------------------------------------------------- login

  @Test
  void logging_in_returns_an_access_token_with_its_expiry_and_a_refresh_token() {
    AccountDetails account = new AccountDetails(7L, "ada", "hashed");
    IssuedRefreshToken refresh = new IssuedRefreshToken("refresh", NOW.plusSeconds(600));
    when(authenticationManager.authenticate(any()))
        .thenReturn(new UsernamePasswordAuthenticationToken(account, null, List.of()));
    when(jwtUtils.generateAccessToken(7L))
        .thenReturn(new AccessToken("access", NOW.plusSeconds(60)));
    when(refreshTokenService.issue(7L)).thenReturn(refresh);

    Session session = service.login(" ada ", "correct horse");

    assertThat(session.accessToken()).isEqualTo("access");
    assertThat(session.expiresAt()).isEqualTo(NOW.plusSeconds(60));
    assertThat(session.refreshToken()).isSameAs(refresh);
    ArgumentCaptor<UsernamePasswordAuthenticationToken> sent =
        ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
    verify(authenticationManager).authenticate(sent.capture());
    assertThat(sent.getValue().getPrincipal()).isEqualTo("ada");
  }

  @Test
  void bad_credentials_propagate_so_they_become_invalid_credentials() {
    when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("no"));

    assertThatThrownBy(() -> service.login("ada", "wrong"))
        .isInstanceOf(BadCredentialsException.class);
    verifyNoInteractions(refreshTokenService);
  }

  @Test
  void a_login_without_a_username_or_password_is_422_and_never_authenticates() {
    assertThatThrownBy(() -> service.login(" ", ""))
        .isInstanceOfSatisfying(
            ValidationFailedException.class, e -> assertThat(e.getErrors()).hasSize(2));
    verifyNoInteractions(authenticationManager);
  }

  // ---------------------------------------------------------------- refresh and logout

  @Test
  void refreshing_returns_a_new_access_token_and_the_replacement_refresh_token() {
    IssuedRefreshToken next = new IssuedRefreshToken("next", NOW.plusSeconds(600));
    when(refreshTokenService.rotate("old")).thenReturn(new Rotation(7L, next));
    when(jwtUtils.generateAccessToken(7L))
        .thenReturn(new AccessToken("access", NOW.plusSeconds(60)));

    Session session = service.refresh("old");

    assertThat(session.accessToken()).isEqualTo("access");
    assertThat(session.refreshToken()).isSameAs(next);
  }

  @Test
  void logging_out_revokes_the_token_and_never_fails() {
    service.logout("t");
    service.logout(null);

    verify(refreshTokenService).revoke("t");
    verify(refreshTokenService).revoke(null);
  }

  // ---------------------------------------------------------------- metrics

  private double count(String name, String... tags) {
    return meters.get(name).tags(tags).counter().count();
  }

  @Test
  void a_successful_login_is_counted() {
    AccountDetails account = new AccountDetails(7L, "ada", "hashed");
    when(authenticationManager.authenticate(any()))
        .thenReturn(new UsernamePasswordAuthenticationToken(account, null, List.of()));
    when(jwtUtils.generateAccessToken(7L)).thenReturn(new AccessToken("a", NOW.plusSeconds(60)));
    when(refreshTokenService.issue(7L))
        .thenReturn(new IssuedRefreshToken("r", NOW.plusSeconds(600)));

    service.login("ada", "correct horse");

    assertThat(count("auth.logins", "kind", "user", "outcome", "success")).isEqualTo(1);
  }

  @Test
  void a_failed_login_is_counted() {
    when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("no"));

    assertThatThrownBy(() -> service.login("ada", "wrong"))
        .isInstanceOf(BadCredentialsException.class);

    assertThat(count("auth.logins", "kind", "user", "outcome", "failure")).isEqualTo(1);
  }

  @Test
  void a_login_that_is_not_valid_is_not_counted_as_a_failed_login() {
    assertThatThrownBy(() -> service.login(" ", "")).isInstanceOf(ValidationFailedException.class);

    assertThat(meters.find("auth.logins").counters()).isEmpty();
  }

  @Test
  void refreshes_are_counted_by_outcome() {
    when(refreshTokenService.rotate("good"))
        .thenReturn(new Rotation(7L, new IssuedRefreshToken("next", NOW.plusSeconds(600))));
    when(refreshTokenService.rotate("bad"))
        .thenThrow(
            new ApiException(
                ErrorCode.REFRESH_TOKEN_INVALID, ErrorCode.REFRESH_TOKEN_INVALID.defaultDetail()));
    when(jwtUtils.generateAccessToken(7L)).thenReturn(new AccessToken("a", NOW.plusSeconds(60)));

    service.refresh("good");
    assertThatThrownBy(() -> service.refresh("bad")).isInstanceOf(ApiException.class);

    assertThat(count("auth.refreshes", "outcome", "success")).isEqualTo(1);
    assertThat(count("auth.refreshes", "outcome", "failure")).isEqualTo(1);
  }
}
