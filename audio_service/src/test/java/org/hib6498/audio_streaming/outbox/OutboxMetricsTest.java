package org.hib6498.audio_streaming.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class OutboxMetricsTest {
  private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

  private final OutboxRepository repository = mock(OutboxRepository.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  private void register() {
    new OutboxMetrics(repository, registry, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private double gauge(String name) {
    return registry.get(name).gauge().value();
  }

  @Test
  void the_counts_come_from_the_table_when_they_are_read() {
    when(repository.countPending()).thenReturn(4L);
    when(repository.countFailing()).thenReturn(1L);
    register();

    assertThat(gauge("outbox.messages.pending")).isEqualTo(4);
    assertThat(gauge("outbox.messages.failing")).isEqualTo(1);

    when(repository.countPending()).thenReturn(0L);
    assertThat(gauge("outbox.messages.pending")).isZero();
  }

  @Test
  void the_age_is_how_long_the_oldest_pending_message_has_waited() {
    when(repository.oldestPendingCreatedAt())
        .thenReturn(Timestamp.from(NOW.minusSeconds(90)));
    register();

    assertThat(gauge("outbox.oldest.pending.age")).isEqualTo(90.0);
  }

  @Test
  void with_nothing_waiting_the_age_is_zero() {
    when(repository.oldestPendingCreatedAt()).thenReturn(null);
    register();

    assertThat(gauge("outbox.oldest.pending.age")).isZero();
  }
}
