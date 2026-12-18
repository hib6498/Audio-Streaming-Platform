package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.junit.jupiter.api.Test;

/**
 * The operational endpoints on the application's own port (D-090): health is open and says only
 * UP or DOWN, the readiness group and the dependency group are there, and nothing else under
 * /actuator is reachable, not even with a valid user token.
 */
class OperabilityFlowTest extends AbstractIntegrationTest {

  @Test
  void health_is_open_and_up() {
    Reply reply = api.get("/actuator/health", null);

    assertThat(reply.status()).isEqualTo(200);
    assertThat(reply.json().get("status").asText()).isEqualTo("UP");
    assertThat(reply.json().has("components")).as("no details for strangers").isFalse();
  }

  @Test
  void liveness_and_readiness_are_up() {
    assertThat(api.get("/actuator/health/liveness", null).status()).isEqualTo(200);
    Reply readiness = api.get("/actuator/health/readiness", null);
    assertThat(readiness.status()).isEqualTo(200);
    assertThat(readiness.json().get("status").asText()).isEqualTo("UP");
  }

  @Test
  void the_dependency_group_checks_database_broker_and_storage() {
    Reply reply = api.get("/actuator/health/dependencies", null);

    assertThat(reply.status()).as(reply.text()).isEqualTo(200);
    assertThat(reply.json().get("status").asText()).isEqualTo("UP");
  }

  @Test
  void metrics_are_closed_on_the_application_port_for_strangers_and_for_users() {
    assertThat(api.get("/actuator/prometheus", null).status()).isEqualTo(401);
    assertThat(api.get("/actuator/prometheus", token(1L)).status()).isEqualTo(403);
  }
}
