package org.hib6498.engagement.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.hib6498.engagement.catalog.CatalogRepository;
import org.hib6498.engagement.catalog.CatalogService;
import org.hib6498.engagement.catalog.CatalogType;
import org.hib6498.engagement.plays.PlayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Each test uses its own track and user ids, so none depends on another. */
class PlayFlowTest extends AbstractIntegrationTest {
  @LocalServerPort private int port;
  @Autowired private CatalogRepository catalog;
  @Autowired private CatalogService catalogService;
  @Autowired private PlayService plays;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void a_retried_play_counts_once_and_anonymous_plays_count() {
    catalog.present(CatalogType.TRACK, 2001);
    UUID playId = UUID.randomUUID();

    assertThat(play(2001, playId, 30L).statusCode()).isEqualTo(204);
    assertThat(play(2001, playId, 30L).statusCode()).isEqualTo(204);
    assertThat(play(2001, UUID.randomUUID(), null).statusCode()).isEqualTo(204);
    plays.countNewPlays();
    plays.countNewPlays();

    assertThat(get("/tracks/stats?ids=2001", null).body()).contains("\"playCount\":2");
  }

  @Test
  void counting_from_two_places_at_once_counts_every_play_once() {
    catalog.present(CatalogType.TRACK, 2002);
    for (long user = 200; user < 230; user++) play(2002, UUID.randomUUID(), user);

    CompletableFuture<Integer> one = CompletableFuture.supplyAsync(plays::countNewPlays);
    CompletableFuture<Integer> two = CompletableFuture.supplyAsync(plays::countNewPlays);
    one.join();
    two.join();

    assertThat(get("/tracks/stats?ids=2002", null).body()).contains("\"playCount\":30");
  }

  @Test
  void repeating_one_track_too_often_is_refused() {
    catalog.present(CatalogType.TRACK, 2003);
    for (int i = 0; i < 10; i++) {
      assertThat(play(2003, UUID.randomUUID(), 300L).statusCode()).isEqualTo(204);
    }

    HttpResponse<String> refused = play(2003, UUID.randomUUID(), 300L);

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.headers().firstValue("Retry-After")).isPresent();
  }

  @Test
  void history_lists_each_track_once_newest_first_and_forgets_deleted_tracks() {
    catalog.present(CatalogType.TRACK, 2004);
    catalog.present(CatalogType.TRACK, 2005);
    play(2004, UUID.randomUUID(), 31L);
    play(2005, UUID.randomUUID(), 31L);
    play(2004, UUID.randomUUID(), 31L);

    assertThat(get("/me/recently-played", 31L).body())
        .contains("\"items\":[2004,2005]", "\"totalItems\":2");

    catalogService.trackDeleted(2004);

    assertThat(get("/me/recently-played", 31L).body()).contains("\"items\":[2005]");
    assertThat(play(2004, UUID.randomUUID(), 31L).body()).contains("TRACK_NOT_FOUND");
  }

  @Test
  void history_needs_a_login() {
    assertThat(get("/me/recently-played", null).statusCode()).isEqualTo(401);
  }

  private HttpResponse<String> play(long trackId, UUID playId, Long userId) {
    String body = "{\"trackId\":" + trackId + ",\"playId\":\"" + playId + "\"}";
    return send(
        request("/plays", userId)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)));
  }

  private HttpResponse<String> get(String path, Long userId) {
    return send(request(path, userId));
  }

  private HttpRequest.Builder request(String path, Long userId) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path));
    if (userId != null) request.header("Authorization", "Bearer " + token(userId));
    return request;
  }

  private HttpResponse<String> send(HttpRequest.Builder request) {
    return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).join();
  }

  private static String token(long userId) {
    return JWT.create()
        .withSubject("User")
        .withIssuer("a-ms")
        .withClaim("id", Long.toString(userId))
        .withExpiresAt(Instant.now().plusSeconds(600))
        .sign(Algorithm.RSA256(null, (RSAPrivateKey) KEYS.getPrivate()));
  }
}
