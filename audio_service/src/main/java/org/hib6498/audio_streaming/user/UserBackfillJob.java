package org.hib6498.audio_streaming.user;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs {@link UserBackfill} once when the service has started and then on a schedule (hourly by
 * default, property {@code users.backfill.cron}; {@code -} switches the schedule off, and
 * {@code users.backfill.on-startup=false} the start-up run).
 *
 * <p>The work happens on its own thread, never on the scheduler's: the scheduler is shared with
 * the outbox relay and the upload reconciliation, and a slow auth_service must not delay those. A
 * run that finds the previous one still going does nothing. An outage is a warning, not a failure:
 * the next run tries again.
 */
@Slf4j
@Component
public class UserBackfillJob {
  private final UserBackfill backfill;
  private final boolean runOnStartup;
  private final AtomicBoolean running = new AtomicBoolean(false);
  private final ExecutorService executor =
      Executors.newSingleThreadExecutor(
          task -> {
            Thread thread = new Thread(task, "user-backfill");
            thread.setDaemon(true);
            return thread;
          });

  public UserBackfillJob(
      UserBackfill backfill, @Value("${users.backfill.on-startup:true}") boolean runOnStartup) {
    this.backfill = backfill;
    this.runOnStartup = runOnStartup;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onStartup() {
    if (runOnStartup) trigger();
  }

  @Scheduled(cron = "${users.backfill.cron:0 17 * * * *}")
  public void onSchedule() {
    trigger();
  }

  /** Starts a run in the background unless one is already going. True if one was started. */
  boolean trigger() {
    if (!running.compareAndSet(false, true)) return false;
    try {
      executor.execute(
          () -> {
            try {
              runOnce();
            } finally {
              running.set(false);
            }
          });
      return true;
    } catch (RejectedExecutionException shuttingDown) {
      running.set(false);
      return false;
    }
  }

  /** One run, on the calling thread. Never throws. */
  void runOnce() {
    try {
      UserBackfill.Result result = backfill.run();
      if (result.added() > 0 || result.corrected() > 0) {
        log.info(
            "User backfill | seen={} | added={} | corrected={}",
            result.seen(),
            result.added(),
            result.corrected());
      }
    } catch (AuthUnavailableException e) {
      log.warn("User backfill skipped, auth_service is not available | reason={}", e.getMessage());
    } catch (RuntimeException e) {
      log.error("User backfill failed; it will run again on schedule", e);
    }
  }

  @PreDestroy
  void stop() {
    executor.shutdownNow();
  }
}
