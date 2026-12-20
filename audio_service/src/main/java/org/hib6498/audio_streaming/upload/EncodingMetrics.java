package org.hib6498.audio_streaming.upload;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import org.springframework.stereotype.Component;

/**
 * What the transcoding pipeline looks like from this service:
 *
 * <ul>
 *   <li>{@code uploads.encoding.in.flight} and {@code uploads.encoding.oldest.age}: tracks sent for
 *       encoding whose answer has not been taken in, and how long the oldest has waited. Read from
 *       the table when scraped.
 *   <li>{@code uploads.encoding.duration{outcome}}: time from "the client said done" until the
 *       track left ENCODING. Outcome {@code succeeded} or {@code failed} (the worker answered),
 *       {@code recovered} or {@code lost} (the reconciler had to step in).
 *   <li>{@code uploads.reconciliation.actions{action}}: what the reconciler had to do.
 * </ul>
 *
 * The worker itself has no metrics endpoint: how long it takes is measured here, end to end.
 */
@Component
public class EncodingMetrics {
  public static final String SUCCEEDED = "succeeded";
  public static final String FAILED = "failed";
  public static final String RECOVERED = "recovered";
  public static final String LOST = "lost";
  public static final String RESENT = "resent";
  public static final String ABANDONED = "abandoned";

  private final MeterRegistry registry;

  public EncodingMetrics(StorageStatusRepository sessions, MeterRegistry registry, Clock clock) {
    this.registry = registry;
    Gauge.builder(
            "uploads.encoding.in.flight", () -> sessions.countUnsettled(UploadStatus.COMPLETED))
        .description("Tracks sent for encoding whose answer has not been taken in")
        .register(registry);
    Gauge.builder(
            "uploads.encoding.oldest.age",
            () -> {
              Timestamp oldest = sessions.oldestUnsettledCompletedAt(UploadStatus.COMPLETED);
              if (oldest == null) return 0.0;
              return Math.max(
                  0, Duration.between(oldest.toInstant(), clock.instant()).toMillis() / 1000.0);
            })
        .description("How long the oldest track still being encoded has waited")
        .baseUnit("seconds")
        .register(registry);
  }

  /** One encoding is over: how long it took and how it ended. */
  public void encoded(Duration took, String outcome) {
    Timer.builder("uploads.encoding.duration")
        .description("Time from the upload being completed until the track left ENCODING")
        .tag("outcome", outcome)
        .serviceLevelObjectives(
            Duration.ofSeconds(10),
            Duration.ofSeconds(30),
            Duration.ofMinutes(1),
            Duration.ofMinutes(2),
            Duration.ofMinutes(5),
            Duration.ofMinutes(15),
            Duration.ofMinutes(30))
        .register(registry)
        .record(took);
  }

  /**
   * The reconciler had to act: {@code recovered}, {@code lost}, {@code resent} or {@code
   * abandoned}.
   */
  public void reconciled(String action) {
    registry.counter("uploads.reconciliation.actions", "action", action).increment();
  }
}
