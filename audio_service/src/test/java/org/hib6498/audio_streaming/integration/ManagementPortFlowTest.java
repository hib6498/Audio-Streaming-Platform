package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The deployment shape: the operational endpoints live on a port of their own, need no
 * token there, and do not exist on the application's port. Runs in a context of its own (one more
 * start-up), because the management port is a start-up property.
 */
@AutoConfigureObservability
class ManagementPortFlowTest extends AbstractIntegrationTest {
  private static final int MANAGEMENT_PORT = freePort();

  @DynamicPropertySource
  static void managementPort(DynamicPropertyRegistry registry) {
    registry.add("management.server.port", () -> MANAGEMENT_PORT);
  }

  private static int freePort() {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private final ApiClient management = new ApiClient("http://localhost:" + MANAGEMENT_PORT);

  @Test
  void the_probes_answer_on_the_management_port_without_a_token() {
    assertThat(management.get("/actuator/health/liveness", null).status()).isEqualTo(200);
    assertThat(management.get("/actuator/health/readiness", null).status()).isEqualTo(200);
  }

  @Test
  void the_metrics_answer_there_and_name_the_things_an_operator_watches() {
    Reply reply = management.get("/actuator/prometheus", null);

    assertThat(reply.status()).isEqualTo(200);
    String text = reply.text();
    assertThat(text).contains("outbox_messages_pending");
    assertThat(text).contains("outbox_oldest_pending_age_seconds");
    assertThat(text).contains("uploads_encoding_in_flight");
    assertThat(text).contains("broker_queue_messages{", "queue=\"track.transcode.dlq\"");
  }

  @Test
  void the_application_port_does_not_serve_them() {
    assertThat(api.get("/actuator/prometheus", null).status()).isEqualTo(404);
  }
}
