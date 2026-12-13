package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

/** Logging in as this service: caching, renewal, and what happens when auth_service is down. */
class TokenManagerTest {
  private static final String LOGIN = "http://auth.test/api/v1/internal/service/login";
  private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");

  private MockRestServiceServer server;
  private MutableClock clock;
  private TokenManager manager;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl("http://auth.test/api/v1");
    server = MockRestServiceServer.bindTo(builder).build();
    clock = new MutableClock(START);
    AuthClientProperties properties =
        new AuthClientProperties(
            Duration.ofSeconds(2), Duration.ofSeconds(3), Duration.ZERO, Duration.ofSeconds(5));
    manager = new TokenManager(builder.build(), "audio-service", "s3cret", clock, properties);
  }

  private static ResponseCreator token(String value, String expiresAt) {
    return withSuccess(
        "{\"accessToken\":\"" + value + "\",\"expiresAt\":\"" + expiresAt + "\"}",
        MediaType.APPLICATION_JSON);
  }

  private void expectLogin(ResponseCreator answer) {
    server.expect(requestTo(LOGIN)).andExpect(method(HttpMethod.POST)).andRespond(answer);
  }

  @Test
  void the_first_call_logs_in_with_the_clients_id_and_secret_and_later_calls_reuse_the_token() {
    server
        .expect(requestTo(LOGIN))
        .andExpect(jsonPath("$.id").value("audio-service"))
        .andExpect(jsonPath("$.secret").value("s3cret"))
        .andRespond(token("tok-1", "2026-12-01T10:15:00Z"));

    assertThat(manager.getToken()).isEqualTo("tok-1");
    assertThat(manager.getToken()).isEqualTo("tok-1");

    server.verify(); // exactly one login
  }

  @Test
  void the_token_is_renewed_thirty_seconds_before_it_expires() {
    expectLogin(token("tok-1", "2026-12-01T10:01:00Z"));
    expectLogin(token("tok-2", "2026-12-01T10:05:00Z"));

    assertThat(manager.getToken()).isEqualTo("tok-1");
    clock.set(START.plusSeconds(29)); // 31 s left: still good
    assertThat(manager.getToken()).isEqualTo("tok-1");
    clock.set(START.plusSeconds(31)); // 29 s left: renew
    assertThat(manager.getToken()).isEqualTo("tok-2");

    server.verify();
  }

  @Test
  void a_failed_login_is_an_outage_and_the_next_calls_do_not_try_again_during_the_back_off() {
    expectLogin(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);
    clock.set(START.plusSeconds(4));
    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);

    server.verify(); // one login attempt, not two
  }

  @Test
  void after_the_back_off_the_login_is_tried_again() {
    expectLogin(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    expectLogin(token("tok-1", "2026-12-01T10:15:00Z"));

    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);
    clock.set(START.plusSeconds(6));

    assertThat(manager.getToken()).isEqualTo("tok-1");
    server.verify();
  }

  @Test
  void a_connection_that_fails_is_an_outage_too() {
    expectLogin(
        request -> {
          throw new IOException("Connection refused");
        });

    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void a_token_that_has_not_expired_keeps_being_used_while_renewal_fails() {
    expectLogin(token("tok-1", "2026-12-01T10:01:00Z"));
    expectLogin(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

    assertThat(manager.getToken()).isEqualTo("tok-1");
    clock.set(START.plusSeconds(40)); // due for renewal, but still valid for 20 s
    assertThat(manager.getToken()).isEqualTo("tok-1");
    clock.set(START.plusSeconds(44)); // inside the back-off (until +45): no second attempt
    assertThat(manager.getToken()).isEqualTo("tok-1");

    server.verify();
  }

  @Test
  void once_the_token_has_expired_and_renewal_fails_there_is_nothing_to_use() {
    expectLogin(token("tok-1", "2026-12-01T10:01:00Z"));
    expectLogin(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

    manager.getToken();
    clock.set(START.plusSeconds(61));

    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void a_refused_token_is_forgotten_so_the_next_call_logs_in_again() {
    expectLogin(token("tok-1", "2026-12-01T10:15:00Z"));
    expectLogin(token("tok-2", "2026-12-01T10:15:00Z"));

    assertThat(manager.getToken()).isEqualTo("tok-1");
    manager.rejected("tok-1");

    assertThat(manager.getToken()).isEqualTo("tok-2");
    server.verify();
  }

  @Test
  void rejecting_a_token_that_was_already_replaced_does_not_throw_away_the_new_one() {
    expectLogin(token("tok-1", "2026-12-01T10:15:00Z"));

    assertThat(manager.getToken()).isEqualTo("tok-1");
    manager.rejected("some-older-token");

    assertThat(manager.getToken()).isEqualTo("tok-1");
    server.verify(); // still one login
  }

  @Test
  void a_login_that_auth_service_refuses_is_an_outage() {
    expectLogin(withStatus(HttpStatus.UNAUTHORIZED));

    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void an_answer_without_a_token_is_not_accepted() {
    expectLogin(withSuccess("{\"accessToken\":\"\",\"expiresAt\":null}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(manager::getToken).isInstanceOf(AuthUnavailableException.class);
  }

  /** A clock the test moves by hand. */
  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void set(Instant instant) {
      this.now = instant;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
