package org.hib6498.auth_microservice.audio_client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.hib6498.auth_microservice.utils.AuthMetrics;
import org.hib6498.auth_microservice.utils.JWTUtils;
import org.hib6498.auth_microservice.utils.JWTUtils.AccessToken;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

class ServiceAuthServiceTest {
  private final AuthenticationManager manager = mock(AuthenticationManager.class);
  private final JWTUtils jwtUtils = mock(JWTUtils.class);
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final LoginThrottle throttle =
      new LoginThrottle(Clock.systemUTC(), 2, Duration.ofMinutes(5));
  private final ServiceAuthService service =
      new ServiceAuthService(manager, jwtUtils, throttle, new AuthMetrics(meters));

  private double count(String name, String... tags) {
    return meters.get(name).tags(tags).counter().count();
  }

  @Test
  void the_right_secret_gets_a_token_and_is_counted() {
    Service client = mock(Service.class);
    when(client.getClientId()).thenReturn("audio");
    when(manager.authenticate(any()))
        .thenReturn(new UsernamePasswordAuthenticationToken(client, null, List.of()));
    AccessToken token = new AccessToken("t", Instant.now().plusSeconds(60));
    when(jwtUtils.generateServiceToken("audio")).thenReturn(token);

    assertThat(service.login("audio", "secret", "10.0.0.1")).isSameAs(token);

    assertThat(count("auth.logins", "kind", "service", "outcome", "success")).isEqualTo(1);
  }

  @Test
  void a_wrong_secret_is_counted_and_still_an_authentication_failure() {
    when(manager.authenticate(any())).thenThrow(new BadCredentialsException("no"));

    assertThatThrownBy(() -> service.login("audio", "wrong", "10.0.0.1"))
        .isInstanceOf(BadCredentialsException.class);

    assertThat(count("auth.logins", "kind", "service", "outcome", "failure")).isEqualTo(1);
  }

  @Test
  void after_too_many_wrong_secrets_even_the_right_one_is_refused_without_being_checked() {
    when(manager.authenticate(any())).thenThrow(new BadCredentialsException("no"));
    for (int i = 0; i < 2; i++) {
      assertThatThrownBy(() -> service.login("audio", "wrong", "10.0.0.1"))
          .isInstanceOf(BadCredentialsException.class);
    }
    org.mockito.Mockito.clearInvocations(manager);

    assertThatThrownBy(() -> service.login("audio", "right", "10.0.0.1"))
        .isInstanceOf(TooManyRequestsException.class);

    verifyNoInteractions(manager);
    assertThat(meters.get("auth.service.login.throttled").counter().count()).isEqualTo(1);
  }

  @Test
  void another_address_is_not_affected() {
    when(manager.authenticate(any())).thenThrow(new BadCredentialsException("no"));
    for (int i = 0; i < 2; i++) {
      assertThatThrownBy(() -> service.login("audio", "wrong", "10.0.0.1"))
          .isInstanceOf(BadCredentialsException.class);
    }

    assertThatThrownBy(() -> service.login("audio", "wrong", "10.0.0.2"))
        .isInstanceOf(BadCredentialsException.class); // checked, not throttled
  }
}
