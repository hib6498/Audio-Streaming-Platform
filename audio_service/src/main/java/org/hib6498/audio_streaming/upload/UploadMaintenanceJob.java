package org.hib6498.audio_streaming.upload;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the upload reconciliation on a schedule (every five minutes by default). The schedule is a
 * property so a test can switch it off ("-") and call the service itself.
 */
@Slf4j
@Component
public class UploadMaintenanceJob {
  private final UploadReconciliation reconciliation;

  public UploadMaintenanceJob(UploadReconciliation reconciliation) {
    this.reconciliation = reconciliation;
  }

  @Scheduled(cron = "${uploads.maintenance.cron:0 */5 * * * *}")
  public void run() {
    try {
      int encodings = reconciliation.sweepStuckEncodings();
      int abandoned = reconciliation.discardAbandonedUploads();
      if (encodings > 0 || abandoned > 0) {
        log.info(
            "Upload maintenance | encodingsHandled={} | abandonedRemoved={}", encodings, abandoned);
      }
    } catch (RuntimeException e) {
      log.error("Upload maintenance failed; it will run again on schedule", e);
    }
  }
}
