package org.hib6498.auth_microservice.store;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Health contributor {@code storage}: can the service reach its object store? It asks for an object
 * that does not exist, which a working store answers with "not there".
 *
 * <p>A health check that can hang is worse than none, so the question is asked on a thread of its
 * own and given {@code health.storage.timeout-ms} (2 s) to answer, and the answer is kept for
 * {@code health.storage.cache-ms} (10 s) so that frequent probes do not become load on the store.
 * The error text is not put in the answer (health may be read by anyone); it is in the log.
 */
@Component
public class StorageHealthIndicator implements HealthIndicator {
  /** Any key will do: a missing object is the normal, cheap answer. */
  private static final StorageKey PROBE = new StorageKey("health/probe");

  private final ObjectStorage storage;
  private final Clock clock;
  private final long timeoutMillis;
  private final Duration cacheFor;
  private final ExecutorService asker =
      Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "storage-health");
        thread.setDaemon(true);
        return thread;
      });

  private Health last;
  private Instant checkedAt;

  public StorageHealthIndicator(
      ObjectStorage storage,
      Clock clock,
      @Value("${health.storage.timeout-ms:2000}") long timeoutMillis,
      @Value("${health.storage.cache-ms:10000}") long cacheMillis) {
    this.storage = storage;
    this.clock = clock;
    this.timeoutMillis = timeoutMillis;
    this.cacheFor = Duration.ofMillis(cacheMillis);
  }

  @Override
  public synchronized Health health() {
    Instant now = clock.instant();
    if (last != null && now.isBefore(checkedAt.plus(cacheFor))) return last;
    last = check();
    checkedAt = now;
    return last;
  }

  private Health check() {
    Future<?> answer =
        asker.submit(() -> {
          try (StoredObject ignored = storage.get(PROBE).orElse(null)) {
            // an object that does not exist answers "empty"; a broken store throws
          }
          return null;
        });
    try {
      answer.get(timeoutMillis, TimeUnit.MILLISECONDS);
      return Health.up().build();
    } catch (TimeoutException e) {
      answer.cancel(true);
      return down("no answer within " + timeoutMillis + " ms", null);
    } catch (ExecutionException e) {
      return down(e.getCause().getClass().getSimpleName(), e.getCause());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return down("interrupted", null);
    }
  }

  private static Health down(String reason, Throwable cause) {
    org.slf4j.LoggerFactory.getLogger(StorageHealthIndicator.class)
        .warn("Object storage health check failed: {}", reason, cause);
    return Health.down().withDetail("reason", reason).build();
  }

  @PreDestroy
  void stop() {
    asker.shutdownNow();
  }
}
