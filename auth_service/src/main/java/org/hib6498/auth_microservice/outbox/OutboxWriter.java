package org.hib6498.auth_microservice.outbox;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Where a use case puts a message it wants sent. The row is written in the caller's transaction, so
 * the message exists if and only if the change that caused it was committed. Calling this with no
 * transaction open is a mistake and fails at once.
 */
@Service
public class OutboxWriter {
  private final OutboxRepository repository;
  private final MessageConverter converter;
  private final Clock clock;

  public OutboxWriter(OutboxRepository repository, MessageConverter converter, Clock clock) {
    this.repository = repository;
    this.converter = converter;
    this.clock = clock;
  }

  /** Stores {@code message}, serialized exactly as it would be if it were sent directly. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void enqueue(String exchange, String routingKey, Object message) {
    Message serialized = converter.toMessage(message, new MessageProperties());
    Timestamp now = Timestamp.from(clock.instant());
    repository.save(
        new OutboxMessageEntity()
            .setExchange(exchange)
            .setRoutingKey(routingKey)
            .setPayload(new String(serialized.getBody(), StandardCharsets.UTF_8))
            .setCreatedAt(now)
            .setNextAttemptAt(now)
            // Whoever is being served right now (an HTTP request, a reconciliation step)
            .setCorrelationId(MDC.get("correlationId")));
  }
}
