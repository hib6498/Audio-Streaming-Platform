package com.akash.auth_microservice.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/**
 * The whole auth service, started for real against PostgreSQL and RabbitMQ in containers, and
 * driven over HTTP: sign up, sign in, the refresh-token cookie, and the user event that
 * audio_service lives on. Needs Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String EVENTS_QUEUE = "it-user-events";

  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-bookworm");
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management");
  static Path keysDir;
  static Path storageDir;

  static {
    try {
      keysDir = Files.createTempDirectory("auth-it-keys");
      storageDir = Files.createTempDirectory("auth-it-avatars");
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      KeyPair pair = generator.generateKeyPair();
      Files.writeString(keysDir.resolve("public.pem"), pem("PUBLIC KEY", pair.getPublic().getEncoded()));
      Files.writeString(keysDir.resolve("private.pem"), pem("PRIVATE KEY", pair.getPrivate().getEncoded()));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    POSTGRES.start();
    RABBIT.start();
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    registry.add("spring.rabbitmq.host", RABBIT::getHost);
    registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
    registry.add("spring.rabbitmq.username", () -> "guest");
    registry.add("spring.rabbitmq.password", () -> "guest");
    registry.add("rsa.public-key", () -> keysDir.resolve("public.pem").toUri().toString());
    registry.add("rsa.private-key", () -> keysDir.resolve("private.pem").toUri().toString());
    registry.add("STORAGE_LOCATION", storageDir::toString);
    registry.add("ACCESS_TOKEN_EXPIRATION", () -> "15");
    registry.add("REFRESH_TOKEN_EXPIRATION", () -> "7");
    registry.add("REFRESH_COOKIE_SECURE", () -> "false");
    registry.add("server.servlet.context-path", () -> "/api/v1");
  }

  @LocalServerPort int port;
  @Autowired RabbitTemplate rabbit;
  @Autowired AmqpAdmin amqpAdmin;

  private final TestRestTemplate rest =
      new TestRestTemplate(new RestTemplateBuilder().requestFactory(JdkClientHttpRequestFactory::new));
  private String base;

  @BeforeEach
  void setUp() {
    base = "http://localhost:" + port + "/api/v1";
    // listen to the user events like audio_service does
    TopicExchange exchange = new TopicExchange("user.exchange");
    Queue queue = new Queue(EVENTS_QUEUE, false, false, true);
    amqpAdmin.declareExchange(exchange);
    amqpAdmin.declareQueue(queue);
    amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("user.info"));
    amqpAdmin.purgeQueue(EVENTS_QUEUE);
  }

  @Test
  void sign_up_sign_in_refresh_and_sign_out() throws Exception {
    String suffix = Long.toString(System.nanoTime(), 36);
    String username = "ada_" + suffix;
    String email = "ada_" + suffix + "@example.com";

    // --- register
    Reply registered =
        post("/auth/register", null, Map.of(
            "username", username, "email", email, "password", "correct horse", "displayName", "Ada"));
    assertThat(registered.status()).as(registered.text()).isEqualTo(201);
    long userId = registered.json().get("userId").asLong();
    assertThat(registered.headers.getLocation().getPath()).isEqualTo("/api/v1/users/" + userId);
    assertThat(registered.json().has("email")).as("the email is never public").isFalse();

    // --- audio_service is told about the new user
    Message event = rabbit.receive(EVENTS_QUEUE, 10_000);
    assertThat(event).as("a user event must be published after registering").isNotNull();
    JsonNode payload = JSON.readTree(event.getBody());
    assertThat(payload.get("userId").asLong()).isEqualTo(userId);
    assertThat(payload.get("username").asText()).isEqualTo(username);
    assertThat(payload.get("displayName").asText()).isEqualTo("Ada");

    // --- duplicates and bad input
    assertProblem(post("/auth/register", null, Map.of(
        "username", username, "email", "other_" + email, "password", "correct horse", "displayName", "Dup")),
        409, "USERNAME_TAKEN");
    assertProblem(post("/auth/register", null, Map.of(
        "username", "other_" + suffix, "email", email.toUpperCase(), "password", "correct horse", "displayName", "Dup")),
        409, "EMAIL_TAKEN");
    assertProblem(post("/auth/register", null, Map.of(
        "username", "a!", "email", "nope", "password", "short", "displayName", "")),
        422, "VALIDATION_FAILED");

    // --- login, by username and by email
    assertProblem(post("/auth/login", null, Map.of("username", username, "password", "wrong password")),
        401, "INVALID_CREDENTIALS");
    Reply login = post("/auth/login", null, Map.of("username", email, "password", "correct horse"));
    assertThat(login.status()).as(login.text()).isEqualTo(200);
    String accessToken = login.json().get("accessToken").asText();
    assertThat(login.json().get("expiresAt").asText()).endsWith("Z");
    String setCookie = refreshCookieHeader(login);
    assertThat(setCookie).contains("HttpOnly").contains("SameSite=Lax").contains("Path=/api/v1/auth");
    String firstRefresh = cookieValue(setCookie);

    // --- the private profile
    Reply me = get("/users/me", accessToken);
    assertThat(me.status()).isEqualTo(200);
    assertThat(me.json().get("email").asText()).isEqualTo(email);
    assertProblem(get("/users/me", null), 401, "UNAUTHENTICATED");
    assertProblem(get("/users/me", "not.a.jwt"), 401, "TOKEN_INVALID");

    Reply patched = send(HttpMethod.PATCH, "/users/me", accessToken, "{ \"description\": \"Hello\" }", null);
    assertThat(patched.status()).isEqualTo(200);
    assertThat(patched.json().get("description").asText()).isEqualTo("Hello");

    // --- the public profile has no username and no email
    Reply publicProfile = get("/users/" + userId, null);
    assertThat(publicProfile.status()).isEqualTo(200);
    assertThat(publicProfile.json().has("email")).isFalse();
    assertThat(publicProfile.json().has("username")).isFalse();
    assertThat(get("/users/" + userId + "/avatar", null).contentType()).startsWith("image/");
    assertProblem(get("/users/999999999", null), 404, "USER_NOT_FOUND");

    // --- refresh rotates the token, and the used one is dead
    Reply refreshed = send(HttpMethod.POST, "/auth/refresh", null, null, firstRefresh);
    assertThat(refreshed.status()).as(refreshed.text()).isEqualTo(200);
    String secondRefresh = cookieValue(refreshCookieHeader(refreshed));
    assertThat(secondRefresh).isNotEqualTo(firstRefresh);
    assertProblem(send(HttpMethod.POST, "/auth/refresh", null, null, firstRefresh), 401, "REFRESH_TOKEN_INVALID");

    // --- a fresh session for the logout check (replaying a used token ends the old session)
    Reply again = post("/auth/login", null, Map.of("username", username, "password", "correct horse"));
    String liveRefresh = cookieValue(refreshCookieHeader(again));
    Reply loggedOut = send(HttpMethod.POST, "/auth/logout", null, null, liveRefresh);
    assertThat(loggedOut.status()).isEqualTo(204);
    assertProblem(send(HttpMethod.POST, "/auth/refresh", null, null, liveRefresh), 401, "REFRESH_TOKEN_INVALID");
    assertThat(send(HttpMethod.POST, "/auth/logout", null, null, null).status())
        .as("logging out without a cookie is still fine")
        .isEqualTo(204);
  }

  // ------------------------------------------------------------------ helpers

  private record Reply(int status, HttpHeaders headers, byte[] body) {
    JsonNode json() {
      try {
        return JSON.readTree(body);
      } catch (IOException e) {
        throw new UncheckedIOException(new String(body, StandardCharsets.UTF_8), e);
      }
    }

    String text() {
      return new String(body, StandardCharsets.UTF_8);
    }

    String contentType() {
      return headers.getFirst(HttpHeaders.CONTENT_TYPE);
    }
  }

  private Reply get(String path, String token) {
    return send(HttpMethod.GET, path, token, null, null);
  }

  private Reply post(String path, String token, Object body) {
    try {
      return send(HttpMethod.POST, path, token, JSON.writeValueAsString(body), null);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Reply send(HttpMethod method, String path, String token, String jsonBody, String refreshCookie) {
    HttpHeaders headers = new HttpHeaders();
    if (token != null) headers.setBearerAuth(token);
    if (jsonBody != null) headers.setContentType(MediaType.APPLICATION_JSON);
    if (refreshCookie != null) headers.add(HttpHeaders.COOKIE, "jwtRT=" + refreshCookie);
    ResponseEntity<byte[]> response =
        rest.exchange(base + path, method, new HttpEntity<>(jsonBody, headers), byte[].class);
    byte[] body = response.getBody() == null ? new byte[0] : response.getBody();
    return new Reply(response.getStatusCode().value(), response.getHeaders(), body);
  }

  private static String refreshCookieHeader(Reply reply) {
    return reply.headers.getOrEmpty(HttpHeaders.SET_COOKIE).stream()
        .filter(c -> c.startsWith("jwtRT="))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No jwtRT cookie in " + reply.headers));
  }

  private static String cookieValue(String setCookie) {
    String pair = setCookie.substring(0, setCookie.indexOf(';') < 0 ? setCookie.length() : setCookie.indexOf(';'));
    return pair.substring("jwtRT=".length());
  }

  private static void assertProblem(Reply reply, int status, String code) {
    assertThat(reply.status()).as(reply.text()).isEqualTo(status);
    assertThat(reply.contentType()).contains("application/problem+json");
    assertThat(reply.json().get("code").asText()).isEqualTo(code);
  }

  private static String pem(String type, byte[] der) {
    String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
    return "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
  }
}
