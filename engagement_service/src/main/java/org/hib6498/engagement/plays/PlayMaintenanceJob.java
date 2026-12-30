package org.hib6498.engagement.plays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PlayMaintenanceJob {
  private final PlayService plays;
  private final int retentionDays;

  public PlayMaintenanceJob(
      PlayService plays, @Value("${plays.retention-days:90}") int retentionDays) {
    this.plays = plays;
    this.retentionDays = retentionDays;
  }

  @Scheduled(cron = "${plays.count.cron:*/5 * * * * *}")
  public void count() {
    int counted;
    do {
      counted = plays.countNewPlays();
    } while (counted == PlayService.COUNT_BATCH);
  }

  @Scheduled(cron = "${plays.purge.cron:0 30 3 * * *}")
  public void purge() {
    plays.removeOldEvents(retentionDays);
  }
}
