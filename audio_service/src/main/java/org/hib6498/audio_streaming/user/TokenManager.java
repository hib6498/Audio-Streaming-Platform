package org.hib6498.audio_streaming.user;

import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * The access token audio_service uses when it calls auth_service (the "authWebClient" sends it on
 * every request), refreshed shortly before it expires.
 */
@Component
public class TokenManager {

  private final WebClient loginClient;
  private final String clientId;
  private final String secret;

  @Getter private String accessToken;

  private Instant expiresAt;

  public TokenManager(
      @Qualifier("loginWebClient") WebClient loginClient,
      @Value("${CLIENT_ID}") String clientId,
      @Value("${CLIENT_SECRET}") String secret) {
    this.loginClient = loginClient;
    this.clientId = clientId;
    this.secret = secret;
  }

  public synchronized String getToken() {
    if (accessToken == null
        || expiresAt == null
        || Instant.now().isAfter(expiresAt.minusSeconds(30))) {

      refreshToken();
    }

    return accessToken;
  }

  public synchronized void refreshToken() {

    TokenResponse response =
        loginClient
            .post()
            .uri("/internal/service/login")
            .bodyValue(
                Map.of(
                    "id", clientId,
                    "secret", secret))
            .retrieve()
            .bodyToMono(TokenResponse.class)
            .block();

    if (response != null) {
      this.accessToken = response.accessToken();
      this.expiresAt = response.expiresAt();
    }
  }

  private record TokenResponse(String accessToken, Instant expiresAt) {}
}
