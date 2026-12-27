package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.hib6498.audio_streaming.upload.events.TrackProcessingCompleteEvent;
import org.hib6498.audio_streaming.user.UserInfoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Object;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole audio service, started for real against PostgreSQL, RabbitMQ an S3-compatible store and
 * Redis (all in containers), and driven over HTTP the way a client would. The transcoding worker and the
 * auth service are played by the test. Needs Docker.
 *
 * <p>Containers start once per test run and are shared by every subclass, as is the Spring context.
 * Each test class uses its own user ids so tests do not step on each other.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractIntegrationTest {
  protected static final String TRACK_BUCKET = "music-store";
  protected static final String ASSET_BUCKET = "music-store-assets";
  protected static final String JOBS_QUEUE = "track.transcode";
  protected static final String RESULTS_QUEUE = "track.transcode.complete";
  protected static final JsonMapper JSON = JsonMapper.builder().build();

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.4-bookworm");
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management");
  static final GarageContainer GARAGE = new GarageContainer();
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:8.2").withExposedPorts(6379);
  static final TestKeys KEYS = TestKeys.generate();
  static final FakeAuthService AUTH = new FakeAuthService();

  static {
    System.setProperty("aws.requestChecksumCalculation", "when_required");
    System.setProperty("aws.responseChecksumValidation", "when_required");
    POSTGRES.start();
    RABBIT.start();
    GARAGE.start();
    REDIS.start();
    GARAGE.createBucket(TRACK_BUCKET);
    GARAGE.createBucket(ASSET_BUCKET);
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    // A transaction is the boundary of a use case: nothing may rely on a session staying open
    // after it (Phase 6). A lazy load outside one now fails here instead of working by accident.
    registry.add("spring.jpa.open-in-view", () -> "false");

    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));

    registry.add("spring.rabbitmq.host", RABBIT::getHost);
    registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
    registry.add("spring.rabbitmq.username", () -> "guest");
    registry.add("spring.rabbitmq.password", () -> "guest");
    // The outbox relay only calls a message sent once the broker has confirmed it.
    registry.add("spring.rabbitmq.publisher-confirm-type", () -> "simple");

    registry.add("spring.cloud.aws.credentials.access-key", () -> GarageContainer.ACCESS_KEY);
    registry.add("spring.cloud.aws.credentials.secret-key", () -> GarageContainer.SECRET_KEY);
    registry.add("spring.cloud.aws.region.static", () -> GarageContainer.REGION);
    registry.add("spring.cloud.aws.s3.endpoint", GARAGE::s3Endpoint);
    registry.add("spring.cloud.aws.s3.path-style-access-enabled", () -> "true");
    registry.add("s3.track-bucket", () -> TRACK_BUCKET);
    registry.add("s3.assets-bucket", () -> ASSET_BUCKET);

    registry.add("rsa.public-key", KEYS::publicKeyLocation);
    registry.add("server.servlet.context-path", () -> "/api/v1");
    // auth_service is played by FakeAuthService. It is NOT started unless a test starts it, so a
    // call to it is refused, as an outage would be, and must fail loudly (503 AUTH_UNAVAILABLE).
    registry.add("AUTH_SERVICE_BASE_URL", AUTH::baseUrl);
    registry.add("CLIENT_ID", () -> FakeAuthService.CLIENT_ID);
    registry.add("CLIENT_SECRET", () -> FakeAuthService.SECRET);
    // Tests drive the backfill themselves, and a failed login must not make the next test wait.
    registry.add("users.backfill.on-startup", () -> "false");
    registry.add("users.backfill.cron", () -> "-");
    registry.add("auth.client.login-failure-backoff", () -> "0s");
    registry.add("auth.client.read-timeout", () -> "2s");

    // Operational endpoints (Phase 11): the same settings a deployment uses, except the port.
    registry.add("management.endpoints.web.exposure.include", () -> "health,info,prometheus");
    registry.add("management.endpoint.health.probes.enabled", () -> "true");
    registry.add("management.endpoint.health.group.readiness.include", () -> "readinessState,db");
    registry.add(
        "management.endpoint.health.group.dependencies.include", () -> "db,rabbit,storage,redis");
  }

  @LocalServerPort protected int port;
  @Autowired protected RabbitTemplate rabbit;
  @Autowired protected S3Client s3;
  @Autowired protected UserInfoRepository userInfoRepository;

  protected ApiClient api;

  private final HttpClient storageHttp =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @BeforeEach
  void createClient() {
    api = new ApiClient("http://localhost:" + port + "/api/v1");
  }

  /** auth_service is down again, and knows nobody, at the start of every test. */
  @AfterEach
  void authServiceGoesAway() {
    AUTH.stop();
    AUTH.clearUsers();
  }

  // ---------------------------------------------------------------- users and tokens

  /** Delivers a user event, as auth_service would, and waits until the replica has the user. */
  protected void seedUser(long userId, String username, String displayName) {
    publishUserEvent(userId, username, displayName);
    await()
        .atMost(Duration.ofSeconds(15))
        .until(() ->
            userInfoRepository
                .findById(userId)
                .map(u -> displayName.equals(u.getDisplayName()))
                .orElse(false));
  }

  protected void publishUserEvent(long userId, String username, String displayName) {
    Map<String, Object> event = new java.util.LinkedHashMap<>();
    event.put("userId", userId);
    event.put("username", username);
    event.put("displayName", displayName);
    event.put("profilePic", null);
    MessageProperties properties = new MessageProperties();
    properties.setContentType("application/json");
    try {
      rabbit.send(
          "user.exchange", "user.info", new Message(JSON.writeValueAsBytes(event), properties));
    } catch (JacksonException e) {
      throw new IllegalStateException(e);
    }
  }

  protected String token(long userId) {
    return KEYS.userToken(userId, Instant.now().plusSeconds(600));
  }

  protected String expiredToken(long userId) {
    return KEYS.userToken(userId, Instant.now().minusSeconds(60));
  }

  // ---------------------------------------------------------------- assertions

  protected static void assertProblem(Reply reply, int status, String code) {
    assertThat(reply.status()).as("status of %s", reply.text()).isEqualTo(status);
    assertThat(reply.contentType()).contains("application/problem+json");
    JsonNode body = reply.json();
    assertThat(body.get("status").asInt()).isEqualTo(status);
    assertThat(body.get("code").asString()).isEqualTo(code);
  }

  protected static byte[] randomBytes(int size) {
    byte[] bytes = new byte[size];
    new Random(42).nextBytes(bytes);
    return bytes;
  }

  protected static byte[] png() {
    try {
      java.awt.image.BufferedImage image =
          new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      javax.imageio.ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  // ---------------------------------------------------------------- storage

  /** The keys of the objects under a prefix in a bucket. */
  protected List<String> storedKeys(String bucket, String prefix) {
    return s3
        .listObjectsV2(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix).build())
        .contents()
        .stream()
        .map(S3Object::key)
        .toList();
  }

  // ---------------------------------------------------------------- uploads

  /** Starts an upload through the API and returns the 201 reply. */
  protected Reply startUpload(String token, String title, int sizeBytes) {
    return api.postJson(
        "/uploads",
        token,
        Map.of("title", title, "contentType", "audio/mpeg", "sizeBytes", sizeBytes));
  }

  /** Sends the file to storage with the upload URL, like the browser does. Returns the status. */
  protected int sendToStorage(JsonNode upload, byte[] bytes) {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(upload.get("uploadUrl").asString()))
            .header("Content-Type", upload.get("headers").get("Content-Type").asString())
            .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
            .build();
    try {
      return storageHttp.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  /** Downloads a URL (a stream URL) and returns the bytes. */
  protected byte[] download(String url) {
    HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
    try {
      HttpResponse<byte[]> response =
          storageHttp.send(request, HttpResponse.BodyHandlers.ofByteArray());
      assertThat(response.statusCode()).isEqualTo(200);
      return response.body();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  // ---------------------------------------------------------------- the transcoding worker

  /** The jobs the service queued for a track: waits for the first, then looks for duplicates. */
  protected List<TrackProcessEvent> jobsFor(long trackId) {
    List<TrackProcessEvent> found = new ArrayList<>();
    long deadline = System.currentTimeMillis() + 15_000;
    while (found.isEmpty() && System.currentTimeMillis() < deadline) {
      drainJobs(trackId, found);
    }
    sleep(1000);
    drainJobs(trackId, found);
    return found;
  }

  private void drainJobs(long trackId, List<TrackProcessEvent> into) {
    Message message;
    while ((message = rabbit.receive(JOBS_QUEUE, 500)) != null) {
      try {
        TrackProcessEvent job = JSON.readValue(message.getBody(), TrackProcessEvent.class);
        if (job.trackId() != null && job.trackId() == trackId) into.add(job);
      } catch (JacksonException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  /** The worker finished: the result is in storage and the success event is sent. */
  protected void workerSucceeds(TrackProcessEvent job, byte[] transcoded) {
    s3.putObject(
        PutObjectRequest.builder()
            .bucket(TRACK_BUCKET)
            .key(job.outputKey())
            .contentType("audio/ogg")
            .build(),
        RequestBody.fromBytes(transcoded));
    rabbit.convertAndSend(
        RESULTS_QUEUE,
        new TrackProcessingCompleteEvent(job.trackId(), job.outputKey(), "SUCCESS", null, null));
  }

  protected void workerFails(TrackProcessEvent job, String error) {
    rabbit.convertAndSend(
        RESULTS_QUEUE,
        new TrackProcessingCompleteEvent(job.trackId(), null, "FAILED", error, null));
  }

  protected void awaitTrackStatus(String token, long trackId, String status) {
    await()
        .atMost(Duration.ofSeconds(20))
        .pollInterval(Duration.ofMillis(250))
        .until(() -> {
          Reply reply = api.get("/tracks/" + trackId, token);
          return reply.status() == 200 && status.equals(reply.json().get("status").asString());
        });
  }

  /**
   * The whole happy path: upload, complete, transcode, READY. Returns the track id. The original
   * and the transcoded file are both in storage afterwards.
   */
  protected long publishTrack(String token, String title) {
    byte[] original = randomBytes(2048);
    Reply created = startUpload(token, title, original.length);
    assertThat(created.status()).as(created.text()).isEqualTo(201);
    JsonNode upload = created.json();
    long trackId = upload.get("trackId").asLong();

    assertThat(sendToStorage(upload, original)).isEqualTo(200);
    Reply completed =
        api.postEmpty("/uploads/" + upload.get("uploadId").asLong() + "/complete", token);
    assertThat(completed.status()).as(completed.text()).isEqualTo(202);

    List<TrackProcessEvent> jobs = jobsFor(trackId);
    assertThat(jobs).hasSize(1);
    workerSucceeds(jobs.get(0), randomBytes(1024));
    awaitTrackStatus(token, trackId, "READY");
    return trackId;
  }

  /** A track that exists but is still a DRAFT (upload started, never completed). */
  protected long draftTrack(String token, String title) {
    Reply created = startUpload(token, title, 100);
    assertThat(created.status()).as(created.text()).isEqualTo(201);
    return created.json().get("trackId").asLong();
  }

  protected static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  protected static String bodyOf(Object value) {
    try {
      return JSON.writeValueAsString(value);
    } catch (JacksonException e) {
      throw new IllegalStateException(e);
    }
  }

  protected static String utf8(byte[] bytes) {
    return new String(bytes, StandardCharsets.UTF_8);
  }
}
