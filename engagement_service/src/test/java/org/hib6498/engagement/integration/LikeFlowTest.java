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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.hib6498.engagement.catalog.CatalogRepository;
import org.hib6498.engagement.catalog.CatalogService;
import org.hib6498.engagement.catalog.CatalogType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Each test uses its own track and user ids, so none depends on another. */
class LikeFlowTest extends AbstractIntegrationTest {
  @LocalServerPort private int port;
  @Autowired private CatalogRepository catalog;
  @Autowired private CatalogService catalogService;

  private final HttpClient http = HttpClient.newHttpClient();

  @Test
  void liking_and_unliking_are_safe_to_repeat() {
    catalog.present(CatalogType.TRACK, 1001);

    assertThat(send("PUT", "/tracks/1001/like", 1L).statusCode()).isEqualTo(204);
    assertThat(send("PUT", "/tracks/1001/like", 1L).statusCode()).isEqualTo(204);
    assertThat(stats(1001, 1L)).contains("\"likeCount\":1", "\"liked\":true");
    assertThat(stats(1001, null)).contains("\"likeCount\":1", "\"liked\":false");

    assertThat(send("DELETE", "/tracks/1001/like", 1L).statusCode()).isEqualTo(204);
    assertThat(send("DELETE", "/tracks/1001/like", 1L).statusCode()).isEqualTo(204);
    assertThat(stats(1001, 1L)).contains("\"likeCount\":0", "\"liked\":false");
  }

  @Test
  void concurrent_likes_are_all_counted_and_each_only_once() {
    catalog.present(CatalogType.TRACK, 1002);

    List<CompletableFuture<HttpResponse<String>>> requests = new ArrayList<>();
    for (long user = 100; user < 120; user++) {
      requests.add(sendAsync("PUT", "/tracks/1002/like", user));
      requests.add(sendAsync("PUT", "/tracks/1002/like", user));
    }
    requests.forEach(request -> assertThat(request.join().statusCode()).isEqualTo(204));

    assertThat(stats(1002, null)).contains("\"likeCount\":20");
  }

  @Test
  void liked_tracks_are_listed_newest_first_and_leave_with_the_track() {
    catalog.present(CatalogType.TRACK, 1003);
    catalog.present(CatalogType.TRACK, 1004);
    send("PUT", "/tracks/1003/like", 2L);
    send("PUT", "/tracks/1004/like", 2L);

    assertThat(send("GET", "/me/likes?size=1", 2L).body())
        .contains("\"items\":[1004]", "\"totalItems\":2", "\"totalPages\":2");

    catalogService.trackDeleted(1004);

    assertThat(send("GET", "/me/likes", 2L).body()).contains("\"items\":[1003]");
    assertThat(send("PUT", "/tracks/1004/like", 2L).body()).contains("TRACK_NOT_FOUND");
    assertThat(stats(1004, 2L)).contains("\"likeCount\":0");
  }

  @Test
  void changing_likes_and_listing_them_need_a_login() {
    assertThat(send("PUT", "/tracks/1005/like", null).statusCode()).isEqualTo(401);
    assertThat(send("DELETE", "/tracks/1005/like", null).statusCode()).isEqualTo(401);
    assertThat(send("GET", "/me/likes", null).statusCode()).isEqualTo(401);
  }

  private String stats(long trackId, Long userId) {
    return send("GET", "/tracks/stats?ids=" + trackId, userId).body();
  }

  private HttpResponse<String> send(String method, String path, Long userId) {
    return sendAsync(method, path, userId).join();
  }

  private CompletableFuture<HttpResponse<String>> sendAsync(
      String method, String path, Long userId) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
            .method(method, HttpRequest.BodyPublishers.noBody());
    if (userId != null) request.header("Authorization", "Bearer " + token(userId));
    return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString());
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
