package org.hib6498.audio_streaming.outbox;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.RabbitProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends what the outbox holds. Every second (any number of instances may run: they claim different
 * rows) it claims the messages that are due, sends each one and waits for the broker to confirm it,
 * and only then marks it published. A message the broker did not confirm is tried again later, with
 * a growing pause. So a message is delivered at least once; its consumer must (and does) cope with
 * a repeat.
 *
 * <p>No database transaction is open while the broker is being talked to.
 */
@Slf4j
@Component
public class OutboxRelay {
  private static final Duration MAX_RETRY_PAUSE = Duration.ofMinutes(15);
  private static final Duration FIRST_RETRY_PAUSE = Duration.ofSeconds(30);
  /** One poll never runs forever, however much is waiting: the next poll carries on. */
  private static final int MAX_BATCHES_PER_POLL = 20;

  private final OutboxQueue queue;
  private final RabbitTemplate rabbit;
  private final RabbitProperties rabbitProperties;
  private final int batchSize;
  private final Duration lease;
  private final long confirmTimeoutMillis;
  private final Duration keepPublished;

  public OutboxRelay(
      OutboxQueue queue,
      RabbitTemplate rabbit,
      RabbitProperties rabbitProperties,
      @Value("${outbox.batch-size:50}") int batchSize,
      @Value("${outbox.lease-seconds:30}") long leaseSeconds,
      @Value("${outbox.confirm-timeout-ms:5000}") long confirmTimeoutMillis,
      @Value("${outbox.keep-published-days:7}") long keepPublishedDays) {
    this.queue = queue;
    this.rabbit = rabbit;
    this.rabbitProperties = rabbitProperties;
    this.batchSize = batchSize;
    this.lease = Duration.ofSeconds(leaseSeconds);
    this.confirmTimeoutMillis = confirmTimeoutMillis;
    this.keepPublished = Duration.ofDays(keepPublishedDays);
  }

  /** Without broker confirms "sent" would only mean "handed to the network": refuse to start. */
  @PostConstruct
  void requireBrokerConfirms() {
    if (rabbitProperties.getPublisherConfirmType() != ConfirmType.SIMPLE) {
      throw new IllegalStateException(
          "The outbox relay needs publisher confirms: set spring.rabbitmq.publisher-confirm-type=simple");
    }
  }

  /** The schedule is a property so a test can switch it off ("-") and call this itself. */
  @Scheduled(cron = "${outbox.relay.cron:* * * * * *}")
  public void poll() {
    List<OutboxQueue.Due> due;
    int batches = 0;
    do {
      due = queue.claim(batchSize, lease);
      due.forEach(this::send);
      batches++;
    } while (due.size() == batchSize && batches < MAX_BATCHES_PER_POLL);
  }

  @Scheduled(cron = "${outbox.purge.cron:0 15 3 * * *}")
  public void purge() {
    int removed = queue.purgePublishedOlderThan(keepPublished);
    if (removed > 0) log.info("Removed {} published outbox messages", removed);
  }

  private void send(OutboxQueue.Due message) {
    try {
      MessageProperties properties = new MessageProperties();
      properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
      properties.setContentEncoding(StandardCharsets.UTF_8.name());
      properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
      properties.setMessageId("outbox-" + message.id());
      if (message.correlationId() != null) properties.setCorrelationId(message.correlationId());
      Message amqp = new Message(message.payload().getBytes(StandardCharsets.UTF_8), properties);

      rabbit.invoke(
          operations -> {
            operations.send(message.exchange(), message.routingKey(), amqp);
            operations.waitForConfirmsOrDie(confirmTimeoutMillis);
            return null;
          });
      queue.published(message.id());
    } catch (RuntimeException e) {
      Duration pause = retryPause(message.attempts());
      log.warn(
          "Could not send outbox message {} (attempt {}); trying again in {}s",
          message.id(),
          message.attempts(),
          pause.toSeconds(),
          e);
      queue.failed(message.id(), e.toString(), pause);
    }
  }

  /** 30s, 1m, 2m, 4m ... up to 15 minutes. */
  static Duration retryPause(int attempts) {
    long doublings = Math.min(Math.max(attempts - 1, 0), 10);
    Duration pause = FIRST_RETRY_PAUSE.multipliedBy(1L << doublings);
    return pause.compareTo(MAX_RETRY_PAUSE) > 0 ? MAX_RETRY_PAUSE : pause;
  }
}
