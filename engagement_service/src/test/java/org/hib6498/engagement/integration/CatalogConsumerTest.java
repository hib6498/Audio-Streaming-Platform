package org.hib6498.engagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.hib6498.engagement.catalog.CatalogRepository;
import org.hib6498.engagement.catalog.CatalogType;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

/** Publishes what the other services publish, byte for byte from the contract examples. */
class CatalogConsumerTest extends AbstractIntegrationTest {
  @Autowired private RabbitTemplate rabbit;
  @Autowired private CatalogRepository catalog;

  @Test
  void the_contract_example_makes_a_track_known() throws IOException {
    send("catalog.exchange", "track.published", example("catalog-changed.v1.json"));

    await().untilAsserted(() -> assertThat(catalog.exists(CatalogType.TRACK, 42)).isTrue());
  }

  @Test
  void a_late_publication_does_not_revive_a_deleted_track() {
    send("catalog.exchange", "track.deleted", changed("track.deleted", 100));
    send("catalog.exchange", "track.published", changed("track.published", 100));
    // one queue, in order: once this is visible the two above have been handled
    send("catalog.exchange", "track.published", changed("track.published", 101));

    await().untilAsserted(() -> assertThat(catalog.exists(CatalogType.TRACK, 101)).isTrue());
    assertThat(catalog.exists(CatalogType.TRACK, 100)).isFalse();
  }

  @Test
  void a_registered_user_becomes_a_known_artist() throws IOException {
    send("user.exchange", "user.info", example("user-profile-changed.v1.json"));

    await().untilAsserted(() -> assertThat(catalog.exists(CatalogType.ARTIST, 7)).isTrue());
  }

  @Test
  void a_message_that_cannot_be_understood_is_dead_lettered() {
    send("catalog.exchange", "track.renamed", changed("track.renamed", 5));

    Message dead =
        rabbit.receive("engagement.catalog.dlq", Duration.ofSeconds(10).toMillis());

    assertThat(dead).isNotNull();
  }

  private void send(String exchange, String routingKey, String body) {
    MessageProperties properties = new MessageProperties();
    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
    rabbit.send(
        exchange,
        routingKey,
        new Message(body.getBytes(StandardCharsets.UTF_8), properties));
  }

  private static String changed(String type, long id) {
    return "{\"schemaVersion\":1,\"type\":\"" + type + "\",\"id\":" + id + "}";
  }

  private static String example(String name) throws IOException {
    return Files.readString(Path.of("../contracts/events/" + name));
  }
}
