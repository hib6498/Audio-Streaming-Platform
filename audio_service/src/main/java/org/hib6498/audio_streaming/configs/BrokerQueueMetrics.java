package org.hib6498.audio_streaming.configs;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.stereotype.Component;

/**
 * How full the queues of the pipeline are, asked of the broker when the metrics are scraped.
 * {@code broker.queue.messages} is what waits to be taken, {@code broker.queue.consumers}
 * how many readers are attached. Anything above zero in a dead-letter queue is a message that failed
 * for good and needs a person; a work queue that grows while its consumers are zero is a worker
 * that is not running.
 *
 * <p>audio_service declares the queues, so it is the one to ask. A queue the broker does not have
 * reads as NaN (not 0): "no such queue" must not look like "empty".
 */
@Component
public class BrokerQueueMetrics {
  static final List<String> QUEUES =
      List.of(
          RabbitMQConfig.TRACK_EVENTS_QUEUE,
          RabbitMQConfig.TRACK_COMPLETE_QUEUE,
          RabbitMQConfig.USER_QUEUE,
          RabbitMQConfig.deadLetterQueueName(RabbitMQConfig.TRACK_EVENTS_QUEUE),
          RabbitMQConfig.deadLetterQueueName(RabbitMQConfig.TRACK_COMPLETE_QUEUE),
          RabbitMQConfig.deadLetterQueueName(RabbitMQConfig.USER_QUEUE));

  public BrokerQueueMetrics(AmqpAdmin admin, MeterRegistry registry) {
    for (String queue : QUEUES) {
      Gauge.builder("broker.queue.messages", () -> messages(admin, queue))
          .tag("queue", queue)
          .description("Messages waiting in the queue")
          .register(registry);
      Gauge.builder("broker.queue.consumers", () -> consumers(admin, queue))
          .tag("queue", queue)
          .description("Consumers attached to the queue")
          .register(registry);
    }
  }

  private static double messages(AmqpAdmin admin, String queue) {
    QueueInformation info = admin.getQueueInfo(queue);
    return info == null ? Double.NaN : info.getMessageCount();
  }

  private static double consumers(AmqpAdmin admin, String queue) {
    QueueInformation info = admin.getQueueInfo(queue);
    return info == null ? Double.NaN : info.getConsumerCount();
  }
}
