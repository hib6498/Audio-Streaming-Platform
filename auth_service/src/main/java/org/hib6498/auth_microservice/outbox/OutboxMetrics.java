package org.hib6498.auth_microservice.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * What an operator needs to know about the outbox, read from the table when the metrics are
 * scraped: how many messages wait, how many of those have already failed to send, and how long the
 * oldest has waited. A healthy outbox is nearly empty and its oldest message is seconds old; a
 * growing count or age means the broker (or the relay) is not keeping up.
 */
@Component
public class OutboxMetrics {

  public OutboxMetrics(OutboxRepository repository, MeterRegistry registry, Clock clock) {
    Gauge.builder("outbox.messages.pending", () -> repository.countPending())
        .description("Messages written to the outbox and not yet confirmed by the broker")
        .register(registry);
    Gauge.builder("outbox.messages.failing", () -> repository.countFailing())
        .description("Pending outbox messages whose last attempt to send failed")
        .register(registry);
    Gauge.builder("outbox.oldest.pending.age", () -> ageSeconds(repository, clock))
        .description("How long the oldest pending outbox message has waited")
        .baseUnit("seconds")
        .register(registry);
  }

  private static double ageSeconds(OutboxRepository repository, Clock clock) {
    Timestamp oldest = repository.oldestPendingCreatedAt();
    if (oldest == null) return 0;
    return Math.max(0, Duration.between(oldest.toInstant(), clock.instant()).toMillis() / 1000.0);
  }
}
