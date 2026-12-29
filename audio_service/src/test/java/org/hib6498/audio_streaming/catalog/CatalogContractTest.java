package org.hib6498.audio_streaming.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.hib6498.audio_streaming.configs.RabbitMQConfig;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class CatalogContractTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void what_is_sent_matches_the_contract_example() throws IOException {
    byte[] sent =
        new RabbitMQConfig()
            .converter()
            .toMessage(
                new CatalogChanged(1, CatalogChanged.TRACK_PUBLISHED, 42L),
                new MessageProperties())
            .getBody();

    assertThat(json.readTree(sent))
        .isEqualTo(
            json.readTree(
                Files.readAllBytes(Path.of("../contracts/events/catalog-changed.v1.json"))));
  }
}
