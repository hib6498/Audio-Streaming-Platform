package org.hib6498.audio_streaming.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * auth_service's internal endpoints (API contract, section 6) as a tiny HTTP server, so the real
 * client code runs over real HTTP in the integration tests. It is <b>not started</b> unless a test
 * starts it: until then the port refuses connections, which is what an auth_service outage looks
 * like to audio_service.
 *
 * <p>Its address is fixed when the class is created (a free port is picked), because the Spring
 * context shared by the tests is configured with it once. {@link #stop()} and {@link #start()} may
 * be called as often as a test likes.
 */
public final class FakeAuthService {
  public static final String CLIENT_ID = "audio-service";
  public static final String SECRET = "integration-test-secret";

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String PREFIX = "/api/v1/internal";

  private final int port;
  private final ConcurrentSkipListMap<Long, String[]> users = new ConcurrentSkipListMap<>();
  private final AtomicInteger logins = new AtomicInteger();
  private final AtomicInteger userCalls = new AtomicInteger();
  private final AtomicInteger lookupCalls = new AtomicInteger();
  private final AtomicInteger pageCalls = new AtomicInteger();
  private final AtomicInteger issued = new AtomicInteger();
  private volatile int oldestValidToken = 1;
  private volatile boolean hanging;
  private HttpServer server;

  public FakeAuthService() {
    try (ServerSocket probe = new ServerSocket(0)) {
      this.port = probe.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** What audio_service is configured with as {@code AUTH_SERVICE_BASE_URL}. */
  public String baseUrl() {
    return "http://localhost:" + port + "/api/v1";
  }

  public synchronized void start() {
    if (server != null) return;
    try {
      HttpServer created = HttpServer.create(new InetSocketAddress(port), 0);
      created.createContext(PREFIX, this::handle);
      created.setExecutor(
          Executors.newCachedThreadPool(
              task -> {
                Thread thread = new Thread(task, "fake-auth");
                thread.setDaemon(true);
                return thread;
              }));
      created.start();
      server = created;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public synchronized void stop() {
    hanging = false;
    if (server == null) return;
    server.stop(0);
    server = null;
  }

  // ---------------------------------------------------------------- what the test controls

  public void addUser(long id, String username, String displayName) {
    users.put(id, new String[] {username, displayName});
  }

  public void rename(long id, String displayName) {
    String[] user = users.get(id);
    users.put(id, new String[] {user[0], displayName});
  }

  public void clearUsers() {
    users.clear();
  }

  /** Every service token issued so far stops working (as after a restart with other keys). */
  public void revokeServiceTokens() {
    oldestValidToken = issued.get() + 1;
  }

  /** While true, every call waits instead of answering. {@link #stop()} lets them go. */
  public void hang(boolean value) {
    hanging = value;
  }

  public int logins() {
    return logins.get();
  }

  public int userCalls() {
    return userCalls.get();
  }

  public int lookupCalls() {
    return lookupCalls.get();
  }

  public int pageCalls() {
    return pageCalls.get();
  }

  // ---------------------------------------------------------------- the endpoints

  private void handle(HttpExchange exchange) throws IOException {
    try {
      waitWhileHanging();
      String path = exchange.getRequestURI().getPath().substring(PREFIX.length());
      String method = exchange.getRequestMethod();

      if (method.equals("POST") && path.equals("/service/login")) {
        login(exchange);
      } else if (!hasValidToken(exchange)) {
        problem(exchange, 401, "TOKEN_INVALID");
      } else if (method.equals("GET") && path.equals("/users")) {
        page(exchange);
      } else if (method.equals("GET") && path.startsWith("/users/")) {
        one(exchange, path.substring("/users/".length()));
      } else if (method.equals("POST") && path.equals("/users/lookup")) {
        lookup(exchange);
      } else {
        problem(exchange, 404, "NOT_FOUND");
      }
    } catch (RuntimeException e) {
      problem(exchange, 500, "INTERNAL_ERROR");
    } finally {
      exchange.close();
    }
  }

  private void waitWhileHanging() {
    long deadline = System.currentTimeMillis() + 10_000;
    while (hanging && System.currentTimeMillis() < deadline) {
      try {
        Thread.sleep(50);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }

  private void login(HttpExchange exchange) throws IOException {
    JsonNode body = JSON.readTree(read(exchange));
    boolean ok =
        CLIENT_ID.equals(body.path("id").asText()) && SECRET.equals(body.path("secret").asText());
    if (!ok) {
      problem(exchange, 401, "INVALID_CREDENTIALS");
      return;
    }
    logins.incrementAndGet();
    int number = issued.incrementAndGet();
    ObjectNode answer = JSON.createObjectNode();
    answer.put("accessToken", "service-token-" + number);
    answer.put("expiresAt", Instant.now().plusSeconds(900).toString());
    respond(exchange, 200, answer);
  }

  private boolean hasValidToken(HttpExchange exchange) {
    String header = exchange.getRequestHeaders().getFirst("Authorization");
    if (header == null || !header.startsWith("Bearer service-token-")) return false;
    try {
      int number = Integer.parseInt(header.substring("Bearer service-token-".length()));
      return number >= oldestValidToken;
    } catch (NumberFormatException e) {
      return false;
    }
  }

  private void one(HttpExchange exchange, String idText) throws IOException {
    userCalls.incrementAndGet();
    long id = Long.parseLong(idText);
    String[] user = users.get(id);
    if (user == null) {
      problem(exchange, 404, "USER_NOT_FOUND");
      return;
    }
    respond(exchange, 200, userJson(id, user));
  }

  private void lookup(HttpExchange exchange) throws IOException {
    lookupCalls.incrementAndGet();
    JsonNode ids = JSON.readTree(read(exchange)).path("ids");
    if (!ids.isArray() || ids.isEmpty() || ids.size() > 100) {
      problem(exchange, 422, "VALIDATION_FAILED");
      return;
    }
    ArrayNode found = JSON.createArrayNode();
    ArrayNode remaining = JSON.createArrayNode();
    for (JsonNode idNode : ids) {
      String[] user = users.get(idNode.asLong());
      if (user == null) remaining.add(idNode.asLong());
      else found.add(userJson(idNode.asLong(), user));
    }
    ObjectNode answer = JSON.createObjectNode();
    answer.set("users", found);
    answer.set("remaining", remaining);
    respond(exchange, 200, answer);
  }

  private void page(HttpExchange exchange) throws IOException {
    pageCalls.incrementAndGet();
    Map<String, String> query = query(exchange);
    long afterId = Long.parseLong(query.getOrDefault("afterId", "0"));
    int limit = Integer.parseInt(query.getOrDefault("limit", "100"));
    if (limit < 1 || limit > 100) {
      problem(exchange, 422, "VALIDATION_FAILED");
      return;
    }
    List<Map.Entry<Long, String[]>> after = new ArrayList<>(users.tailMap(afterId, false).entrySet());
    List<Map.Entry<Long, String[]>> slice = after.subList(0, Math.min(limit, after.size()));
    ArrayNode items = JSON.createArrayNode();
    for (Map.Entry<Long, String[]> entry : slice) items.add(userJson(entry.getKey(), entry.getValue()));
    ObjectNode answer = JSON.createObjectNode();
    answer.set("users", items);
    if (after.size() > limit) answer.put("nextAfterId", slice.get(slice.size() - 1).getKey());
    else answer.putNull("nextAfterId");
    respond(exchange, 200, answer);
  }

  // ---------------------------------------------------------------- plumbing

  private static ObjectNode userJson(long id, String[] user) {
    ObjectNode node = JSON.createObjectNode();
    node.put("userId", id);
    node.put("displayName", user[1]);
    node.put("username", user[0]);
    node.put("profilePic", "");
    return node;
  }

  private static Map<String, String> query(HttpExchange exchange) {
    Map<String, String> values = new HashMap<>();
    String raw = exchange.getRequestURI().getRawQuery();
    if (raw == null) return values;
    for (String pair : raw.split("&")) {
      int equals = pair.indexOf('=');
      if (equals < 0) continue;
      values.put(
          URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8),
          URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
    }
    return values;
  }

  private static String read(HttpExchange exchange) throws IOException {
    try (InputStream in = exchange.getRequestBody()) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static void problem(HttpExchange exchange, int status, String code) throws IOException {
    ObjectNode body = JSON.createObjectNode();
    body.put("type", "about:blank");
    body.put("status", status);
    body.put("code", code);
    respond(exchange, status, body, "application/problem+json");
  }

  private static void respond(HttpExchange exchange, int status, JsonNode body) throws IOException {
    respond(exchange, status, body, "application/json");
  }

  private static void respond(HttpExchange exchange, int status, JsonNode body, String type)
      throws IOException {
    byte[] bytes = JSON.writeValueAsBytes(body);
    exchange.getResponseHeaders().add("Content-Type", type);
    exchange.sendResponseHeaders(status, bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
