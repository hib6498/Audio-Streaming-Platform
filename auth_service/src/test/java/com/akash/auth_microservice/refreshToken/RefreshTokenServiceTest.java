package com.akash.auth_microservice.refreshToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.akash.auth_microservice.exceptions.ApiException;
import com.akash.auth_microservice.exceptions.ErrorCode;
import com.akash.auth_microservice.refreshToken.RefreshTokenService.IssuedRefreshToken;
import com.akash.auth_microservice.refreshToken.RefreshTokenService.Rotation;
import com.akash.auth_microservice.user.User;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Mock RefreshTokenRepository repository;

  RefreshTokenService service;
  final User user = new User().setUserId(7L);

  @BeforeEach
  void setUp() {
    service = new RefreshTokenService(repository, Clock.fixed(NOW, ZoneOffset.UTC), 7);
  }

  private ApiException failure(Runnable action) {
    try {
      action.run();
    } catch (ApiException e) {
      return e;
    }
    throw new AssertionError("expected an ApiException");
  }

  @Test
  void a_new_token_lives_for_the_configured_number_of_days_not_minutes() {
    IssuedRefreshToken issued = service.issue(user);

    assertThat(issued.expiresAt()).isEqualTo(NOW.plusSeconds(7L * 24 * 3600));
  }

  @Test
  void the_token_is_random_and_only_its_hash_is_stored() {
    IssuedRefreshToken first = service.issue(user);
    IssuedRefreshToken second = service.issue(user);

    ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
    verify(repository, times(2)).save(saved.capture());
    assertThat(first.token()).isNotEqualTo(second.token()).hasSizeGreaterThanOrEqualTo(43);
    RefreshToken stored = saved.getAllValues().get(0);
    assertThat(stored.getTokenHash()).isEqualTo(RefreshTokenService.hash(first.token()));
    assertThat(stored.getTokenHash()).isNotEqualTo(first.token()).hasSize(64);
    assertThat(stored.isRevoked()).isFalse();
    assertThat(stored.getUser()).isSameAs(user);
    assertThat(stored.getExpiresAt()).isEqualTo(Timestamp.from(first.expiresAt()));
  }

  @Test
  void rotating_uses_the_old_token_up_and_issues_a_different_one_for_the_same_user() {
    String hash = RefreshTokenService.hash("old-token");
    when(repository.findById(hash))
        .thenReturn(Optional.of(new RefreshToken().setTokenHash(hash).setUser(user)));
    when(repository.consume(hash, Timestamp.from(NOW))).thenReturn(1);

    Rotation rotation = service.rotate("old-token");

    assertThat(rotation.user()).isSameAs(user);
    assertThat(rotation.token().token()).isNotEqualTo("old-token");
    verify(repository).consume(hash, Timestamp.from(NOW));
  }

  @Test
  void a_token_that_was_already_used_or_has_expired_is_refused_and_nothing_new_is_issued() {
    String hash = RefreshTokenService.hash("used-token");
    when(repository.findById(hash))
        .thenReturn(Optional.of(new RefreshToken().setTokenHash(hash).setUser(user)));
    when(repository.consume(hash, Timestamp.from(NOW))).thenReturn(0);

    ApiException e = failure(() -> service.rotate("used-token"));

    assertThat(e.getCode()).isEqualTo(ErrorCode.REFRESH_TOKEN_INVALID);
    verify(repository, never()).save(any());
  }

  @Test
  void an_unknown_token_is_refused_the_same_way() {
    when(repository.findById(anyString())).thenReturn(Optional.empty());

    assertThat(failure(() -> service.rotate("nope")).getCode())
        .isEqualTo(ErrorCode.REFRESH_TOKEN_INVALID);
  }

  @Test
  void a_missing_or_blank_token_is_refused_without_touching_the_database() {
    assertThat(failure(() -> service.rotate(null)).getCode())
        .isEqualTo(ErrorCode.REFRESH_TOKEN_INVALID);
    assertThat(failure(() -> service.rotate("  ")).getCode())
        .isEqualTo(ErrorCode.REFRESH_TOKEN_INVALID);

    verifyNoInteractions(repository);
  }

  @Test
  void revoking_forgets_the_token_and_a_token_that_is_not_there_is_not_an_error() {
    String hash = RefreshTokenService.hash("t");
    RefreshToken stored = new RefreshToken().setTokenHash(hash);
    when(repository.findById(hash)).thenReturn(Optional.of(stored));

    service.revoke("t");
    service.revoke(null);
    service.revoke("");

    verify(repository).delete(stored);
  }
}
