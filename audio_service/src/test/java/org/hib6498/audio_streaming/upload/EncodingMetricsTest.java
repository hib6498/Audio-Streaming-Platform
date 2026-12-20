package org.hib6498.audio_streaming.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;
import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import org.junit.jupiter.api.Test;

class EncodingMetricsTest {
  private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

  private final StorageStatusRepository sessions = mock(StorageStatusRepository.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final EncodingMetrics metrics =
      new EncodingMetrics(sessions, registry, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void the_encodings_in_flight_come_from_the_table() {
    when(sessions.countUnsettled(UploadStatus.COMPLETED)).thenReturn(3L);

    assertThat(registry.get("uploads.encoding.in.flight").gauge().value()).isEqualTo(3);
  }

  @Test
  void the_oldest_waiting_encoding_is_aged_from_when_the_upload_was_completed() {
    when(sessions.oldestUnsettledCompletedAt(UploadStatus.COMPLETED))
        .thenReturn(Timestamp.from(NOW.minusSeconds(600)));

    assertThat(registry.get("uploads.encoding.oldest.age").gauge().value()).isEqualTo(600.0);
  }

  @Test
  void with_nothing_encoding_the_age_is_zero() {
    when(sessions.oldestUnsettledCompletedAt(UploadStatus.COMPLETED)).thenReturn(null);

    assertThat(registry.get("uploads.encoding.oldest.age").gauge().value()).isZero();
  }

  @Test
  void a_finished_encoding_is_recorded_under_its_outcome() {
    metrics.encoded(Duration.ofSeconds(42), EncodingMetrics.SUCCEEDED);
    metrics.encoded(Duration.ofSeconds(8), EncodingMetrics.FAILED);

    var succeeded = registry.get("uploads.encoding.duration").tag("outcome", "succeeded").timer();
    assertThat(succeeded.count()).isEqualTo(1);
    assertThat(succeeded.totalTime(TimeUnit.SECONDS)).isEqualTo(42.0);
    assertThat(registry.get("uploads.encoding.duration").tag("outcome", "failed").timer().count())
        .isEqualTo(1);
  }

  @Test
  void what_the_reconciler_does_is_counted_by_action() {
    metrics.reconciled(EncodingMetrics.RESENT);
    metrics.reconciled(EncodingMetrics.RESENT);
    metrics.reconciled(EncodingMetrics.LOST);

    assertThat(
            registry
                .get("uploads.reconciliation.actions")
                .tag("action", "resent")
                .counter()
                .count())
        .isEqualTo(2);
    assertThat(
            registry.get("uploads.reconciliation.actions").tag("action", "lost").counter().count())
        .isEqualTo(1);
  }
}
