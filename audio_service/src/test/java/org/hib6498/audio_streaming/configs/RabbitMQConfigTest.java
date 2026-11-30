package org.hib6498.audio_streaming.configs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.DEAD_LETTER_EXCHANGE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.DELIVERY_LIMIT;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.TRACK_COMPLETE_QUEUE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.TRACK_EVENTS_QUEUE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.USER_QUEUE;
import static org.hib6498.audio_streaming.configs.RabbitMQConfig.deadLetterQueueName;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;

/**
 * Phase 1 / Step 4: the declared shape of the RabbitMQ topology. Plain unit tests, no broker.
 * RabbitDeadLetterTopologyTest proves the same topology really works against RabbitMQ.
 */
class RabbitMQConfigTest {

  private final RabbitMQConfig config = new RabbitMQConfig();

  @Test
  void every_pipeline_queue_is_quorum_and_dead_letters_into_its_own_dlq() {
    List<Queue> pipelineQueues =
        List.of(config.profileUpdateQueue(), config.trackEventsQueue(), config.trackCompleteQueue());

    assertThat(pipelineQueues)
        .extracting(Queue::getName)
        .containsExactly(USER_QUEUE, TRACK_EVENTS_QUEUE, TRACK_COMPLETE_QUEUE);

    for (Queue queue : pipelineQueues) {
      assertThat(queue.isDurable()).as(queue.getName() + " durable").isTrue();
      assertThat(queue.getArguments())
          .as(queue.getName() + " arguments")
          .containsEntry("x-queue-type", "quorum")
          .containsEntry("x-dead-letter-exchange", DEAD_LETTER_EXCHANGE)
          .containsEntry("x-dead-letter-routing-key", deadLetterQueueName(queue.getName()))
          .containsEntry("x-delivery-limit", DELIVERY_LIMIT);
    }
  }

  @Test
  void delivery_limit_is_positive() {
    assertThat(DELIVERY_LIMIT).isPositive();
  }

  @Test
  void dead_letter_topology_has_one_direct_exchange_and_one_bound_dlq_per_pipeline_queue() {
    Declarables topology = config.deadLetterTopology();

    assertThat(topology.getDeclarablesByType(DirectExchange.class))
        .extracting(DirectExchange::getName)
        .containsExactly(DEAD_LETTER_EXCHANGE);

    assertThat(topology.getDeclarablesByType(Queue.class))
        .extracting(Queue::getName)
        .containsExactlyInAnyOrder(
            "user.dlq", "track.transcode.dlq", "track.transcode.complete.dlq");

    assertThat(topology.getDeclarablesByType(Binding.class))
        .extracting(Binding::getDestination, Binding::getExchange, Binding::getRoutingKey)
        .containsExactlyInAnyOrder(
            tuple("user.dlq", DEAD_LETTER_EXCHANGE, "user.dlq"),
            tuple("track.transcode.dlq", DEAD_LETTER_EXCHANGE, "track.transcode.dlq"),
            tuple(
                "track.transcode.complete.dlq",
                DEAD_LETTER_EXCHANGE,
                "track.transcode.complete.dlq"));
  }

  @Test
  void dead_letter_queues_are_durable_quorum_and_do_not_dead_letter_further() {
    for (Queue dlq : config.deadLetterTopology().getDeclarablesByType(Queue.class)) {
      assertThat(dlq.isDurable()).isTrue();
      assertThat(dlq.getArguments())
          .containsEntry("x-queue-type", "quorum")
          .doesNotContainKey("x-dead-letter-exchange");
    }
  }
}
