package org.hib6498.engagement.configs;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.stereotype.Component;

/**
 * Depth and reader count of this service's queues. A queue the broker does not have reads as NaN
 * rather than 0, so that it does not look empty.
 */
@Component
public class BrokerQueueMetrics {
  static final List<String> QUEUES =
      List.of(
          RabbitMQConfig.CATALOG_QUEUE,
          RabbitMQConfig.USERS_QUEUE,
          RabbitMQConfig.CATALOG_QUEUE + RabbitMQConfig.DEAD_LETTER_SUFFIX,
          RabbitMQConfig.USERS_QUEUE + RabbitMQConfig.DEAD_LETTER_SUFFIX);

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
