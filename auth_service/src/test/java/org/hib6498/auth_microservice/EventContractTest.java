package org.hib6498.auth_microservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.hib6498.auth_microservice.rabbitmq.RabbitMQConfig;
import org.hib6498.auth_microservice.user.UserProfileChanged;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.MessageConverter;

/**
 * The message auth_service sends, checked against the golden example in contracts/events. The
 * audio_service tests read the same file, so a change here that audio_service does not follow fails
 * a test, not production. Rules: contracts/events/README.md.
 */
class EventContractTest {
  private static final Path GOLDEN = Path.of("../contracts/events/user-profile-changed.v1.json");
  private static final ObjectMapper JSON = new ObjectMapper();

  private final MessageConverter converter = new RabbitMQConfig().converter();

  @Test
  void the_user_message_is_exactly_the_golden_message() throws IOException {
    assertThat(GOLDEN).as("run the tests from auth_service/").exists();

    Message message =
        converter.toMessage(UserProfileChanged.of(7L, "ada77", "Ada"), new MessageProperties());

    JsonNode sent = JSON.readTree(message.getBody());
    assertThat(sent).isEqualTo(JSON.readTree(Files.readString(GOLDEN)));
  }

  @Test
  void the_message_carries_no_password_email_or_token() throws IOException {
    Message message =
        converter.toMessage(UserProfileChanged.of(7L, "ada77", "Ada"), new MessageProperties());

    String body = new String(message.getBody());
    assertThat(body).doesNotContain("password").doesNotContain("email").doesNotContain("token");
  }
}
