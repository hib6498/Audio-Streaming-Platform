package org.hib6498.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"management.server.port=0", "spring.http.clients.read-timeout=1s"})
class GatewayForwardingTest {

  private static final AtomicReference<Headers> RECEIVED = new AtomicReference<>();
  private static final HttpServer ENGAGEMENT = stub(0);
  private static final HttpServer SLOW_AUDIO = stub(3000);

  private final HttpClient client = HttpClient.newHttpClient();

  @Value("${local.server.port}")
  private int port;

  @DynamicPropertySource
  static void services(DynamicPropertyRegistry registry) throws IOException {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0)) {
      closedPort = socket.getLocalPort();
    }
    registry.add("AUTH_SERVICE_URL", () -> "http://localhost:" + closedPort);
    registry.add("AUDIO_SERVICE_URL", () -> url(SLOW_AUDIO));
    registry.add("ENGAGEMENT_SERVICE_URL", () -> url(ENGAGEMENT));
  }

  @AfterAll
  static void stop() {
    ENGAGEMENT.stop(0);
    SLOW_AUDIO.stop(0);
  }

  @Test
  void replacesForwardingHeadersSentByTheClient() throws Exception {
    send(
        request("/api/v1/plays")
            .header("X-Forwarded-For", "203.0.113.9")
            .header("X-Forwarded-Host", "evil.example")
            .header("Forwarded", "for=203.0.113.9"));

    Headers headers = RECEIVED.get();
    assertThat(headers.get("X-Forwarded-For")).containsExactly("127.0.0.1");
    assertThat(headers.get("X-Forwarded-Host")).containsExactly("127.0.0.1:" + port);
    assertThat(String.valueOf(headers.get("Forwarded"))).doesNotContain("203.0.113.9");
  }

  @Test
  void passesOnAnAcceptableCorrelationId() throws Exception {
    send(request("/api/v1/plays").header("X-Correlation-Id", "abc-123"));

    assertThat(RECEIVED.get().get("X-Correlation-Id")).containsExactly("abc-123");
  }

  @Test
  void replacesAnUnacceptableCorrelationId() throws Exception {
    send(request("/api/v1/plays").header("X-Correlation-Id", "not acceptable"));

    assertThat(RECEIVED.get().get("X-Correlation-Id"))
        .singleElement()
        .asString()
        .matches("[0-9a-f-]{36}");
  }

  @Test
  void answersBadGatewayWhenAServiceIsDown() throws Exception {
    HttpResponse<String> response = send(request("/api/v1/auth/login"));

    assertThat(response.statusCode()).isEqualTo(502);
    assertThat(response.body()).contains("\"code\":\"UPSTREAM_UNAVAILABLE\"");
    assertThat(response.headers().allValues("X-Correlation-Id")).hasSize(1);
  }

  @Test
  void answersGatewayTimeoutWhenAServiceIsTooSlow() throws Exception {
    HttpResponse<String> response = send(request("/api/v1/tracks"));

    assertThat(response.statusCode()).isEqualTo(504);
    assertThat(response.body()).contains("\"code\":\"UPSTREAM_TIMEOUT\"");
  }

  private HttpRequest.Builder request(String path) {
    // the IPv4 address, so that the forwarded client address is predictable
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
  }

  private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String url(HttpServer server) {
    return "http://localhost:" + server.getAddress().getPort();
  }

  private static HttpServer stub(long delayMillis) {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            RECEIVED.set(exchange.getRequestHeaders());
            try {
              Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
