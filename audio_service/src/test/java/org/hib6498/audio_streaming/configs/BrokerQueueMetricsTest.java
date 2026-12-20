package org.hib6498.audio_streaming.configs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;

class BrokerQueueMetricsTest {
  private final AmqpAdmin admin = mock(AmqpAdmin.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  @Test
  void every_queue_of_the_pipeline_and_its_dead_letter_queue_has_a_gauge() {
    new BrokerQueueMetrics(admin, registry);

    assertThat(BrokerQueueMetrics.QUEUES)
        .containsExactlyInAnyOrder(
            "track.transcode",
            "track.transcode.complete",
            "user",
            "track.transcode.dlq",
            "track.transcode.complete.dlq",
            "user.dlq");
    for (String queue : BrokerQueueMetrics.QUEUES) {
      assertThat(registry.get("broker.queue.messages").tag("queue", queue).gauge()).isNotNull();
      assertThat(registry.get("broker.queue.consumers").tag("queue", queue).gauge()).isNotNull();
    }
  }

  @Test
  void the_values_are_what_the_broker_says_when_asked() {
    when(admin.getQueueInfo("track.transcode"))
        .thenReturn(new QueueInformation("track.transcode", 7, 2));
    new BrokerQueueMetrics(admin, registry);

    assertThat(
            registry.get("broker.queue.messages").tag("queue", "track.transcode").gauge().value())
        .isEqualTo(7);
    assertThat(
            registry.get("broker.queue.consumers").tag("queue", "track.transcode").gauge().value())
        .isEqualTo(2);
  }

  @Test
  void a_queue_the_broker_does_not_have_is_not_reported_as_empty() {
    when(admin.getQueueInfo("user.dlq")).thenReturn(null);
    new BrokerQueueMetrics(admin, registry);

    assertThat(registry.get("broker.queue.messages").tag("queue", "user.dlq").gauge().value())
        .isNaN();
  }
}
