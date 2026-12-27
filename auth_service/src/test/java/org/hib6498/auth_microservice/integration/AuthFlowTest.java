package org.hib6498.auth_microservice.integration;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.S3Object;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole auth service, started for real against PostgreSQL, RabbitMQ and an S3-compatible store
 * (Garage) and Redis in containers, and driven over HTTP: sign up, sign in, the refresh-token cookie, the
 * user event that audio_service lives on, and avatars in object storage. Needs Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String EVENTS_QUEUE = "it-user-events";
  private static final String SERVICE_SECRET = "integration-test-secret-0123456789abcdef";
  private static final String ASSETS_BUCKET = "music-store-assets";

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.4-bookworm");
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management");
  static final GarageContainer GARAGE = new GarageContainer();
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:8.2").withExposedPorts(6379);
  static Path keysDir;

  static {
    // Garage does not accept the SDK's default trailing request checksum, so checksums are only
    // sent where the S3 protocol requires them. Must be set before the S3Client is built.
    System.setProperty("aws.requestChecksumCalculation", "when_required");
    System.setProperty("aws.responseChecksumValidation", "when_required");

    try {
      keysDir = Files.createTempDirectory("auth-it-keys");
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      KeyPair pair = generator.generateKeyPair();
      Files.writeString(
          keysDir.resolve("public.pem"), pem("PUBLIC KEY", pair.getPublic().getEncoded()));
      Files.writeString(
          keysDir.resolve("private.pem"), pem("PRIVATE KEY", pair.getPrivate().getEncoded()));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    POSTGRES.start();
    RABBIT.start();
    GARAGE.start();
    REDIS.start();
    GARAGE.createBucket(ASSETS_BUCKET);
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    registry.add("spring.rabbitmq.host", RABBIT::getHost);
    registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
    registry.add("spring.rabbitmq.username", () -> "guest");
    registry.add("spring.rabbitmq.password", () -> "guest");
    // The outbox relay only calls a message sent once the broker has confirmed it.
    registry.add("spring.rabbitmq.publisher-confirm-type", () -> "simple");
    registry.add("rsa.public-key", () -> keysDir.resolve("public.pem").toUri().toString());
    registry.add("rsa.private-key", () -> keysDir.resolve("private.pem").toUri().toString());
    registry.add("spring.cloud.aws.credentials.access-key", () -> GarageContainer.ACCESS_KEY);
    registry.add("spring.cloud.aws.credentials.secret-key", () -> GarageContainer.SECRET_KEY);
    registry.add("spring.cloud.aws.region.static", () -> GarageContainer.REGION);
    registry.add("spring.cloud.aws.s3.endpoint", GARAGE::s3Endpoint);
    registry.add("spring.cloud.aws.s3.path-style-access-enabled", () -> "true");
    registry.add("s3.assets-bucket", () -> ASSETS_BUCKET);
    registry.add("ACCESS_TOKEN_EXPIRATION", () -> "15");
    registry.add("REFRESH_TOKEN_EXPIRATION", () -> "7");
    registry.add("REFRESH_COOKIE_SECURE", () -> "false");
    registry.add("AUDIO_SERVICE_CLIENT_SECRET", () -> SERVICE_SECRET);
    registry.add("server.servlet.context-path", () -> "/api/v1");
  }

  @LocalServerPort int port;
  @Autowired RabbitTemplate rabbit;
  @Autowired AmqpAdmin amqpAdmin;
  @Autowired S3Client s3;
  @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

  private final LenientRest rest = new LenientRest();
  private String base;

  @BeforeEach
  void setUp() {
    base = "http://localhost:" + port + "/api/v1";
    // listen to the user events like audio_service does
    TopicExchange exchange = new TopicExchange("user.exchange");
    Queue queue = new Queue(EVENTS_QUEUE, false, true, false);
    amqpAdmin.declareExchange(exchange);
    amqpAdmin.declareQueue(queue);
    amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("user.info"));
    amqpAdmin.purgeQueue(EVENTS_QUEUE);
  }

  @Test
  void redis_is_reachable() {
    redis.opsForValue().set("test:auth", "value", java.time.Duration.ofMinutes(1));

    assertThat(redis.opsForValue().get("test:auth")).isEqualTo("value");
  }

  @Test
  void the_new_user_event_goes_through_the_outbox_and_carries_the_request_id() throws Exception {
    String suffix = Long.toString(System.nanoTime(), 36);
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.add("X-Correlation-Id", "signup-" + suffix);
    String body =
        JSON.writeValueAsString(
            Map.of(
                "username",
                "grace_" + suffix,
                "email",
                "grace_" + suffix + "@example.com",
                "password",
                "correct horse",
                "displayName",
                "Grace"));

    ResponseEntity<byte[]> registered =
        rest.exchange(
            base + "/auth/register",
            HttpMethod.POST,
            new HttpEntity<>(body, headers),
            byte[].class);

    assertThat(registered.getStatusCode().value()).isEqualTo(201);
    assertThat(registered.getHeaders().getFirst("X-Correlation-Id")).isEqualTo("signup-" + suffix);
    long userId = JSON.readTree(registered.getBody()).get("userId").asLong();

    Message event = eventFor(userId);
    assertThat(event).as("the relay should send the event").isNotNull();
    assertThat(JSON.readTree(event.getBody()).get("userId").asLong()).isEqualTo(userId);
    assertThat(event.getMessageProperties().getCorrelationId()).isEqualTo("signup-" + suffix);
    assertThat(event.getMessageProperties().getMessageId()).startsWith("outbox-");

    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(10))
        .until(() ->
            jdbc.queryForObject(
                    "SELECT count(*) FROM outbox_message WHERE published_at IS NOT NULL"
                        + " AND correlation_id = ?",
                    Long.class,
                    "signup-" + suffix)
                == 1L);
  }

  @Test
  void a_user_who_is_registered_always_has_an_event_waiting_even_if_it_is_not_sent_yet() {
    String suffix = Long.toString(System.nanoTime(), 36);

    Reply registered =
        post(
            "/auth/register",
            null,
            Map.of(
                "username",
                "edsger_" + suffix,
                "email",
                "edsger_" + suffix + "@example.com",
                "password",
                "correct horse",
                "displayName",
                "Edsger"));

    assertThat(registered.status()).isEqualTo(201);
    long userId = registered.json().get("userId").asLong();
    // Whether or not a relay has sent it already, the row for this user exists.
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM outbox_message WHERE (payload::jsonb ->> 'userId') = ?",
                Long.class,
                Long.toString(userId)))
        .isEqualTo(1L);
  }

  @Test
  void sign_up_sign_in_refresh_and_sign_out() throws Exception {
    String suffix = Long.toString(System.nanoTime(), 36);
    String username = "ada_" + suffix;
    String email = "ada_" + suffix + "@example.com";

    // --- register
    Reply registered =
        post(
            "/auth/register",
            null,
            Map.of(
                "username",
                username,
                "email",
                email,
                "password",
                "correct horse",
                "displayName",
                "Ada"));
    assertThat(registered.status()).as(registered.text()).isEqualTo(201);
    long userId = registered.json().get("userId").asLong();
    assertThat(registered.headers.getLocation().getPath()).isEqualTo("/api/v1/users/" + userId);
    assertThat(registered.json().has("email")).as("the email is never public").isFalse();

    // --- audio_service is told about the new user
    Message event = eventFor(userId);
    assertThat(event).as("a user event must be published after registering").isNotNull();
    JsonNode payload = JSON.readTree(event.getBody());
    assertThat(payload.get("userId").asLong()).isEqualTo(userId);
    assertThat(payload.get("username").asString()).isEqualTo(username);
    assertThat(payload.get("displayName").asString()).isEqualTo("Ada");

    // --- duplicates and bad input
    assertProblem(
        post(
            "/auth/register",
            null,
            Map.of(
                "username",
                username,
                "email",
                "other_" + email,
                "password",
                "correct horse",
                "displayName",
                "Dup")),
        409,
        "USERNAME_TAKEN");
    assertProblem(
        post(
            "/auth/register",
            null,
            Map.of(
                "username",
                "other_" + suffix,
                "email",
                email.toUpperCase(),
                "password",
                "correct horse",
                "displayName",
                "Dup")),
        409,
        "EMAIL_TAKEN");
    assertProblem(
        post(
            "/auth/register",
            null,
            Map.of("username", "a!", "email", "nope", "password", "short", "displayName", "")),
        422,
        "VALIDATION_FAILED");

    // --- login, by username and by email
    assertProblem(
        post("/auth/login", null, Map.of("username", username, "password", "wrong password")),
        401,
        "INVALID_CREDENTIALS");
    Reply login = post("/auth/login", null, Map.of("username", email, "password", "correct horse"));
    assertThat(login.status()).as(login.text()).isEqualTo(200);
    String accessToken = login.json().get("accessToken").asString();
    assertThat(login.json().get("expiresAt").asString()).endsWith("Z");
    String setCookie = refreshCookieHeader(login);
    assertThat(setCookie)
        .contains("HttpOnly")
        .contains("SameSite=Lax")
        .contains("Path=/api/v1/auth");
    String firstRefresh = cookieValue(setCookie);

    // --- the private profile
    Reply me = get("/users/me", accessToken);
    assertThat(me.status()).isEqualTo(200);
    assertThat(me.json().get("email").asString()).isEqualTo(email);
    assertProblem(get("/users/me", null), 401, "UNAUTHENTICATED");
    assertProblem(get("/users/me", "not.a.jwt"), 401, "TOKEN_INVALID");

    Reply patched =
        send(HttpMethod.PATCH, "/users/me", accessToken, "{ \"description\": \"Hello\" }", null);
    assertThat(patched.status()).isEqualTo(200);
    assertThat(patched.json().get("description").asString()).isEqualTo("Hello");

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
    assertProblem(
        send(HttpMethod.POST, "/auth/refresh", null, null, firstRefresh),
        401,
        "REFRESH_TOKEN_INVALID");

    // --- a fresh session for the logout check (replaying a used token ends the old session)
    Reply again =
        post("/auth/login", null, Map.of("username", username, "password", "correct horse"));
    String liveRefresh = cookieValue(refreshCookieHeader(again));
    Reply loggedOut = send(HttpMethod.POST, "/auth/logout", null, null, liveRefresh);
    assertThat(loggedOut.status()).isEqualTo(204);
    assertProblem(
        send(HttpMethod.POST, "/auth/refresh", null, null, liveRefresh),
        401,
        "REFRESH_TOKEN_INVALID");
    assertThat(send(HttpMethod.POST, "/auth/logout", null, null, null).status())
        .as("logging out without a cookie is still fine")
        .isEqualTo(204);
  }

  @Test
  void an_avatar_lives_in_object_storage_and_replacing_it_removes_the_old_one() {
    long userId = newUser();
    String token = login(lastUsername, "correct horse");
    String prefix = "avatars/users/" + userId + "/";

    // nothing yet: the default image
    assertThat(storedKeys(prefix)).isEmpty();
    assertThat(get("/users/" + userId + "/avatar", null).contentType()).startsWith("image/png");

    // upload
    byte[] first = png(2);
    Reply put = putAvatar(token, first, "image/png");
    assertThat(put.status()).as(put.text()).isEqualTo(204);
    assertThat(storedKeys(prefix)).hasSize(1).allMatch(k -> k.endsWith(".png"));
    Reply served = get("/users/" + userId + "/avatar", null);
    assertThat(served.status()).isEqualTo(200);
    assertThat(served.contentType()).startsWith("image/png");
    assertThat(served.body).isEqualTo(first);

    // replace: a new object, and the old one is gone
    String firstKey = storedKeys(prefix).get(0);
    byte[] second = png(3);
    assertThat(putAvatar(token, second, "image/png").status()).isEqualTo(204);
    assertThat(storedKeys(prefix)).hasSize(1).doesNotContain(firstKey);
    assertThat(get("/users/" + userId + "/avatar", null).body).isEqualTo(second);

    // bad uploads change nothing
    assertProblem(
        putAvatar(token, "not an image".getBytes(), "image/png"), 415, "UNSUPPORTED_MEDIA_TYPE");
    assertProblem(putAvatar(null, second, "image/png"), 401, "UNAUTHENTICATED");
    assertThat(get("/users/" + userId + "/avatar", null).body).isEqualTo(second);
  }

  // ------------------------------------------------------------------ helpers

  private String lastUsername;

  /** Registers a fresh user and returns the id. The username is kept in {@code lastUsername}. */
  @Test
  void audio_service_signs_in_with_the_configured_secret_and_walks_the_user_list() {
    long first = newUser();
    long second = newUser();

    // the secret that used to be in the source code is not a login any more
    assertProblem(
        post(
            "/internal/service/login",
            null,
            Map.of(
                "id", "audio-service", "secret", "WxHdcuRXtW/2QKoA6No99tMGaB4EYwq92YpOV70JeVs=")),
        401,
        "INVALID_CREDENTIALS");
    Reply login =
        post(
            "/internal/service/login",
            null,
            Map.of("id", "audio-service", "secret", SERVICE_SECRET));
    assertThat(login.status()).as(login.text()).isEqualTo(200);
    String serviceToken = login.json().get("accessToken").asString();

    assertProblem(get("/internal/users", null), 401, "UNAUTHENTICATED");

    // one user at a time from just before the first new user: both are met, in order, no email
    java.util.List<Long> seen = new java.util.ArrayList<>();
    long afterId = first - 1;
    for (int guard = 0; guard < 1000; guard++) {
      Reply page = get("/internal/users?afterId=" + afterId + "&limit=1", serviceToken);
      assertThat(page.status()).as(page.text()).isEqualTo(200);
      var users = page.json().get("users");
      assertThat(users.size()).isLessThanOrEqualTo(1);
      for (var user : users) {
        seen.add(user.get("userId").asLong());
        assertThat(user.has("email")).isFalse();
        assertThat(user.has("password")).isFalse();
        assertThat(user.get("username").asString()).isNotBlank();
      }
      var next = page.json().get("nextAfterId");
      if (next == null || next.isNull()) break;
      assertThat(next.asLong()).isGreaterThan(afterId);
      afterId = next.asLong();
    }

    assertThat(seen).contains(first, second);
    assertThat(seen).isSorted();
    assertThat(seen).doesNotHaveDuplicates();
    assertThat(seen.indexOf(first)).isLessThan(seen.indexOf(second));
  }

  @Test
  void the_user_list_refuses_a_bad_page_request_and_a_user_token() {
    newUser();
    String serviceToken =
        post(
                "/internal/service/login",
                null,
                Map.of("id", "audio-service", "secret", SERVICE_SECRET))
            .json()
            .get("accessToken")
            .asString();

    assertProblem(get("/internal/users?limit=0", serviceToken), 422, "VALIDATION_FAILED");
    assertProblem(get("/internal/users?limit=101", serviceToken), 422, "VALIDATION_FAILED");
    assertProblem(get("/internal/users?afterId=-1", serviceToken), 422, "VALIDATION_FAILED");

    // a person's token is not a service token
    String userToken = login(lastUsername, "correct horse");
    assertProblem(get("/internal/users", userToken), 401, "TOKEN_INVALID");
  }

  /**
   * The event for this user. The relay sends events a moment after the request, so an event of an
   * earlier test's user can still arrive after this test's setUp has emptied the queue: skip those.
   */
  private Message eventFor(long userId) throws Exception {
    long deadline = System.currentTimeMillis() + 10_000;
    while (System.currentTimeMillis() < deadline) {
      Message message = rabbit.receive(EVENTS_QUEUE, 500);
      if (message != null && JSON.readTree(message.getBody()).get("userId").asLong() == userId) {
        return message;
      }
    }
    return null;
  }

  private long newUser() {
    String suffix = Long.toString(System.nanoTime(), 36);
    lastUsername = "bo_" + suffix;
    Reply registered =
        post(
            "/auth/register",
            null,
            Map.of(
                "username",
                lastUsername,
                "email",
                lastUsername + "@example.com",
                "password",
                "correct horse",
                "displayName",
                "Bo"));
    assertThat(registered.status()).as(registered.text()).isEqualTo(201);
    return registered.json().get("userId").asLong();
  }

  private String login(String username, String password) {
    Reply login = post("/auth/login", null, Map.of("username", username, "password", password));
    assertThat(login.status()).as(login.text()).isEqualTo(200);
    return login.json().get("accessToken").asString();
  }

  private Reply putAvatar(String token, byte[] bytes, String contentType) {
    ByteArrayResource resource =
        new ByteArrayResource(bytes) {
          @Override
          public String getFilename() {
            return "avatar.bin";
          }
        };
    HttpHeaders partHeaders = new HttpHeaders();
    partHeaders.setContentType(MediaType.parseMediaType(contentType));
    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    form.add("file", new HttpEntity<>(resource, partHeaders));
    HttpHeaders headers = new HttpHeaders();
    if (token != null) headers.setBearerAuth(token);
    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
    ResponseEntity<byte[]> response =
        rest.exchange(
            base + "/users/me/avatar",
            HttpMethod.PUT,
            new HttpEntity<>(form, headers),
            byte[].class);
    byte[] body = response.getBody() == null ? new byte[0] : response.getBody();
    return new Reply(response.getStatusCode().value(), response.getHeaders(), body);
  }

  private java.util.List<String> storedKeys(String prefix) {
    return s3
        .listObjectsV2(ListObjectsV2Request.builder().bucket(ASSETS_BUCKET).prefix(prefix).build())
        .contents()
        .stream()
        .map(S3Object::key)
        .toList();
  }

  private static byte[] png(int size) {
    try {
      java.awt.image.BufferedImage image =
          new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      javax.imageio.ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private record Reply(int status, HttpHeaders headers, byte[] body) {
    JsonNode json() {
      try {
        return JSON.readTree(body);
      } catch (JacksonException e) {
        throw new IllegalStateException(new String(body, StandardCharsets.UTF_8), e);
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
    } catch (JacksonException e) {
      throw new IllegalStateException(e);
    }
  }

  private Reply send(
      HttpMethod method, String path, String token, String jsonBody, String refreshCookie) {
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
    String pair =
        setCookie.substring(
            0, setCookie.indexOf(';') < 0 ? setCookie.length() : setCookie.indexOf(';'));
    return pair.substring("jwtRT=".length());
  }

  private static void assertProblem(Reply reply, int status, String code) {
    assertThat(reply.status()).as(reply.text()).isEqualTo(status);
    assertThat(reply.contentType()).contains("application/problem+json");
    assertThat(reply.json().get("code").asString()).isEqualTo(code);
  }

  private static String pem(String type, byte[] der) {
    String body =
        Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
    return "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
  }
}
