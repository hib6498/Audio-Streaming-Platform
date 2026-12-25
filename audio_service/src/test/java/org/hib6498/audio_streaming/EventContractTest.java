package org.hib6498.audio_streaming;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.hib6498.audio_streaming.configs.RabbitMQConfig;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.hib6498.audio_streaming.upload.events.TrackProcessingCompleteEvent;
import org.hib6498.audio_streaming.user.UserProfileChanged;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.MessageConverter;

/**
 * The messages that cross a service boundary, checked against the golden examples in
 * contracts/events. The worker's tests and auth_service's tests read the same files, so a change on
 * one side that the others do not follow fails a test. Rules: contracts/events/README.md.
 */
class EventContractTest {
  private static final Path CONTRACTS = Path.of("../contracts/events");
  private static final ObjectMapper JSON = new ObjectMapper();

  private final MessageConverter converter = new RabbitMQConfig().converter();

  private static String golden(String name) throws IOException {
    assertThat(CONTRACTS).as("run the tests from audio_service/").isDirectory();
    return Files.readString(CONTRACTS.resolve(name));
  }

  /** A message as the broker would deliver it: JSON, and a header naming some foreign class. */
  private Object receive(String json, Class<?> listenerParameter, String foreignTypeId) {
    MessageProperties properties = new MessageProperties();
    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
    properties.setHeader("__TypeId__", foreignTypeId);
    properties.setInferredArgumentType(listenerParameter);
    return converter.fromMessage(new Message(json.getBytes(StandardCharsets.UTF_8), properties));
  }

  // ---------------------------------------------------------------- what we send

  @Test
  void the_transcode_request_is_exactly_the_golden_message() throws IOException {
    TrackProcessEvent event = TrackProcessEvent.of(42L, "uploads/42/source", "tracks/42/audio.ogg");

    Message message = converter.toMessage(event, new MessageProperties());

    JsonNode sent = JSON.readTree(message.getBody());
    assertThat(sent).isEqualTo(JSON.readTree(golden("track-transcode-requested.v1.json")));
  }

  // ---------------------------------------------------------------- what we receive

  @Test
  void the_worker_success_message_is_understood() throws IOException {
    Object received =
        receive(
            golden("track-transcode-succeeded.v1.json"),
            TrackProcessingCompleteEvent.class,
            "some.Other.Class");

    assertThat(received)
        .isEqualTo(
            new TrackProcessingCompleteEvent(42L, "tracks/42/audio.ogg", "SUCCESS", null, 1));
  }

  @Test
  void the_worker_failure_message_is_understood() throws IOException {
    Object received =
        receive(
            golden("track-transcode-failed.v1.json"),
            TrackProcessingCompleteEvent.class,
            "some.Other.Class");

    assertThat(received)
        .isEqualTo(
            new TrackProcessingCompleteEvent(
                42L, null, "FAILED", "ffmpeg exited with status 1", 1));
  }

  @Test
  void the_user_message_from_auth_service_is_understood() throws IOException {
    Object received =
        receive(
            golden("user-profile-changed.v1.json"),
            UserProfileChanged.class,
            "org.hib6498.auth_microservice.user.UserProfileChanged");

    assertThat(received).isEqualTo(new UserProfileChanged(1, 7L, "ada77", "Ada"));
  }

  // ---------------------------------------------------------------- the rules

  @Test
  void the_type_of_a_message_does_not_come_from_its_header() throws IOException {
    // The old worker named a class that no longer exists; it must make no difference.
    Object received =
        receive(
            golden("track-transcode-succeeded.v1.json"),
            TrackProcessingCompleteEvent.class,
            "org.hib6498.audio_streaming.track.dtos.TrackProcessingCompleteEvent");

    assertThat(received).isInstanceOf(TrackProcessingCompleteEvent.class);
  }

  @Test
  void unknown_fields_are_ignored() throws IOException {
    String withExtra =
        golden("track-transcode-succeeded.v1.json")
            .replace("\"status\"", "\"extra\": true, \"status\"");

    Object received = receive(withExtra, TrackProcessingCompleteEvent.class, "x");

    assertThat(((TrackProcessingCompleteEvent) received).status()).isEqualTo("SUCCESS");
  }

  @Test
  void a_message_without_a_version_is_read_with_no_version_which_means_one() {
    String old = "{\"trackId\":\"42\",\"s3Key\":\"tracks/42/audio.ogg\",\"status\":\"SUCCESS\"}";

    TrackProcessingCompleteEvent received =
        (TrackProcessingCompleteEvent) receive(old, TrackProcessingCompleteEvent.class, "x");

    assertThat(received.schemaVersion()).isNull();
    assertThat(received.trackId()).isEqualTo(42L); // an older worker sent the id as a string
  }

  @Test
  void a_newer_version_is_still_readable_so_the_consumer_can_reject_it_by_name()
      throws IOException {
    String newer =
        golden("track-transcode-succeeded.v1.json")
            .replace("\"schemaVersion\": 1", "\"schemaVersion\": 2");

    TrackProcessingCompleteEvent received =
        (TrackProcessingCompleteEvent) receive(newer, TrackProcessingCompleteEvent.class, "x");

    assertThat(received.schemaVersion()).isEqualTo(2);
  }
}
