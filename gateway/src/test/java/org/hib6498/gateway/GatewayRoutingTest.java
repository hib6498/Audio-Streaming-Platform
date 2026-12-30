package org.hib6498.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "management.server.port=0")
class GatewayRoutingTest {

  private static final List<String> RECEIVED = new CopyOnWriteArrayList<>();
  private static final HttpServer AUTH = stub("auth");
  private static final HttpServer AUDIO = stub("audio");
  private static final HttpServer ENGAGEMENT = stub("engagement");

  private final HttpClient client = HttpClient.newHttpClient();

  @Value("${local.server.port}")
  private int port;

  @DynamicPropertySource
  static void services(DynamicPropertyRegistry registry) {
    registry.add("AUTH_SERVICE_URL", () -> url(AUTH));
    registry.add("AUDIO_SERVICE_URL", () -> url(AUDIO));
    registry.add("ENGAGEMENT_SERVICE_URL", () -> url(ENGAGEMENT));
  }

  @BeforeEach
  void clear() {
    RECEIVED.clear();
  }

  @AfterAll
  static void stop() {
    AUTH.stop(0);
    AUDIO.stop(0);
    ENGAGEMENT.stop(0);
  }

  @ParameterizedTest
  @CsvSource({
    "POST, /api/v1/auth/login, auth",
    "POST, /api/v1/auth/refresh, auth",
    "GET, /api/v1/users/me, auth",
    "PUT, /api/v1/users/me/avatar, auth",
    "GET, /api/v1/users/7, auth",
    "GET, /api/v1/users/7/avatar, auth",
    "GET, /api/v1/users/7/tracks, audio",
    "GET, /api/v1/users/7/playlists, audio",
    "GET, /api/v1/tracks, audio",
    "GET, /api/v1/tracks/5, audio",
    "GET, /api/v1/me/tracks, audio",
    "GET, /api/v1/search/users?q=a, audio",
    "POST, /api/v1/plays, engagement",
    "GET, /api/v1/tracks/stats?ids=1, engagement",
    "PUT, /api/v1/tracks/5/like, engagement",
    "DELETE, /api/v1/tracks/5/like, engagement",
    "GET, /api/v1/me/likes, engagement",
    "GET, /api/v1/me/recently-played, engagement"
  })
  void routesToTheOwningService(String method, String path, String service) throws Exception {
    HttpResponse<String> response =
        send(request(path).method(method, HttpRequest.BodyPublishers.noBody()));

    assertThat(response.body()).isEqualTo(service);
    assertThat(RECEIVED).containsExactly(service + " " + method + " " + path + " - -");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/api/v1/internal",
        "/api/v1/internal/users",
        "/api/v1/internal;x=1/users",
        "/api/v1/%69nternal/users",
        "/api/v1/auth/../internal/users"
      })
  void neverForwardsInternalPaths(String path) throws Exception {
    HttpResponse<String> response = send(request(path));

    assertThat(response.statusCode()).isBetween(400, 499);
    assertThat(RECEIVED).isEmpty();
  }

  @Test
  void passesTokenAndCookieThrough() throws Exception {
    send(
        request("/api/v1/auth/refresh")
            .header("Authorization", "Bearer abc")
            .header("Cookie", "jwtRT=xyz")
            .POST(HttpRequest.BodyPublishers.noBody()));

    assertThat(RECEIVED).containsExactly("auth POST /api/v1/auth/refresh Bearer abc jwtRT=xyz");
  }

  @Test
  void forwardsUploadsLargerThanTheServletDefault() throws Exception {
    byte[] body = new byte[2 * 1024 * 1024];

    HttpResponse<String> response =
        send(
            request("/api/v1/users/me/avatar")
                .header("Content-Type", "multipart/form-data; boundary=b")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body)));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("X-Received-Bytes"))
        .contains(String.valueOf(body.length));
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String url(HttpServer server) {
    return "http://localhost:" + server.getAddress().getPort();
  }

  private static HttpServer stub(String name) {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            int length = exchange.getRequestBody().readAllBytes().length;
            RECEIVED.add(
                String.join(
                    " ",
                    name,
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().toString(),
                    header(exchange.getRequestHeaders().getFirst("Authorization")),
                    header(exchange.getRequestHeaders().getFirst("Cookie"))));
            byte[] reply = name.getBytes();
            exchange.getResponseHeaders().add("X-Received-Bytes", String.valueOf(length));
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String header(String value) {
    return value == null ? "-" : value;
  }
}
