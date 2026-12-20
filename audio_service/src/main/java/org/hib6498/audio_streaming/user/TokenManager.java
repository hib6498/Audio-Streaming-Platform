package org.hib6498.audio_streaming.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * The access token audio_service uses when it calls auth_service, renewed shortly before it
 * expires.
 *
 * <p>Logging in is one call with timeouts, made by one thread at a time on purpose: a burst of
 * requests must not become a burst of logins. If the login fails, every caller gets {@link
 * AuthUnavailableException} at once for {@code loginFailureBackoff} instead of each one waiting out
 * its own failing attempt. A token that has not yet expired keeps being used while renewal is
 * failing.
 */
@Slf4j
@Component
public class TokenManager {
  private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofSeconds(30);
  private static final String LOGIN_PATH = "/internal/service/login";

  private final RestClient loginClient;
  private final String clientId;
  private final String secret;
  private final Clock clock;
  private final Duration loginFailureBackoff;

  private volatile Token current;
  private volatile Instant failedUntil = Instant.MIN;

  public TokenManager(
      @Qualifier("loginRestClient") RestClient loginClient,
      @Value("${CLIENT_ID}") String clientId,
      @Value("${CLIENT_SECRET}") String secret,
      Clock clock,
      AuthClientProperties properties) {
    this.loginClient = loginClient;
    this.clientId = clientId;
    this.secret = secret;
    this.clock = clock;
    this.loginFailureBackoff = properties.loginFailureBackoff();
  }

  /** A token that is good now. Throws {@link AuthUnavailableException} if there is none. */
  public String getToken() {
    Token token = current;
    if (token != null && clock.instant().isBefore(token.renewAt())) return token.value();
    return renew();
  }

  /**
   * auth_service refused this token (it has restarted with other keys, say). Forget it so the next
   * call logs in again. Only the token that was refused is forgotten: another thread may already
   * have replaced it.
   */
  public void rejected(String token) {
    Token held = current;
    if (held != null && held.value().equals(token)) current = null;
  }

  private synchronized String renew() {
    Token held = current;
    Instant now = clock.instant();
    // another thread may have renewed while this one waited for the lock
    if (held != null && now.isBefore(held.renewAt())) return held.value();

    if (now.isBefore(failedUntil)) return stillUsableOrFail(held, now, null);

    try {
      Token fresh = login();
      current = fresh;
      failedUntil = Instant.MIN;
      return fresh.value();
    } catch (AuthUnavailableException e) {
      failedUntil = now.plus(loginFailureBackoff);
      return stillUsableOrFail(held, now, e);
    }
  }

  private static String stillUsableOrFail(Token held, Instant now, AuthUnavailableException cause) {
    if (held != null && now.isBefore(held.expiresAt())) return held.value();
    if (cause != null) throw cause;
    throw new AuthUnavailableException("auth_service did not accept this service's login recently");
  }

  private Token login() {
    try {
      LoginResponse response =
          loginClient
              .post()
              .uri(LOGIN_PATH)
              .body(Map.of("id", clientId, "secret", secret))
              .retrieve()
              .body(LoginResponse.class);
      if (response == null
          || response.accessToken() == null
          || response.accessToken().isBlank()
          || response.expiresAt() == null) {
        throw new AuthUnavailableException("auth_service answered the login without a token");
      }
      return new Token(response.accessToken(), response.expiresAt());
    } catch (RestClientResponseException e) {
      if (e.getStatusCode().is4xxClientError()) {
        // a wrong secret does not fix itself: this is for a person to read
        log.error(
            "auth_service refused this service's login ({}). Check CLIENT_ID and CLIENT_SECRET.",
            e.getStatusCode().value());
      } else {
        log.warn("auth_service login failed with {}", e.getStatusCode().value());
      }
      throw new AuthUnavailableException("The login to auth_service failed.", e);
    } catch (RestClientException e) {
      log.warn("auth_service login could not be completed: {}", e.getMessage());
      throw new AuthUnavailableException("The login to auth_service failed.", e);
    }
  }

  private record Token(String value, Instant expiresAt) {
    Instant renewAt() {
      return expiresAt.minus(RENEW_BEFORE_EXPIRY);
    }
  }

  private record LoginResponse(String accessToken, Instant expiresAt) {}
}
