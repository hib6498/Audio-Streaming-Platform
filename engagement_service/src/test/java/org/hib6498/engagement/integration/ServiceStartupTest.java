package org.hib6498.engagement.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

class ServiceStartupTest extends AbstractIntegrationTest {
  @LocalServerPort private int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void the_service_is_healthy_without_a_token() {
    assertThat(get("/actuator/health", null).statusCode()).isEqualTo(200);
  }

  @Test
  void a_request_without_a_token_is_unauthenticated() {
    assertProblem(get("/anything", null), 401, "UNAUTHENTICATED");
  }

  @Test
  void a_bad_token_is_refused() {
    assertProblem(get("/anything", "not-a-token"), 401, "TOKEN_INVALID");
  }

  @Test
  void an_expired_token_is_named_as_such() {
    assertProblem(
        get("/anything", token(Instant.now().minusSeconds(60))), 401, "TOKEN_EXPIRED");
  }

  @Test
  void a_valid_token_gets_past_security() {
    assertProblem(get("/anything", token(Instant.now().plusSeconds(600))), 404, "NOT_FOUND");
  }

  private HttpResponse<String> get(String path, String token) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path));
    if (token != null) request.header("Authorization", "Bearer " + token);
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static void assertProblem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.body()).contains("\"code\":\"" + code + "\"");
  }

  private static String token(Instant expiry) {
    return JWT.create()
        .withSubject("User")
        .withIssuer("a-ms")
        .withClaim("id", "1")
        .withExpiresAt(expiry)
        .sign(Algorithm.RSA256(null, (RSAPrivateKey) KEYS.getPrivate()));
  }
}
