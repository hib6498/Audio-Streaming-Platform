package org.hib6498.audio_streaming.catalog;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Off unless asked for: it is only needed when a consumer of the catalog is new or out of step. */
@Slf4j
@Component
public class CatalogBackfillJob {
  private final CatalogBackfill backfill;
  private final boolean runOnStartup;

  public CatalogBackfillJob(
      CatalogBackfill backfill,
      @Value("${catalog.backfill.on-startup:false}") boolean runOnStartup) {
    this.backfill = backfill;
    this.runOnStartup = runOnStartup;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onStartup() {
    if (!runOnStartup) return;
    // on its own thread so that a large catalog does not delay readiness
    Thread thread = new Thread(this::runOnce, "catalog-backfill");
    thread.setDaemon(true);
    thread.start();
  }

  void runOnce() {
    try {
      CatalogBackfill.Result result = backfill.run();
      log.info(
          "Catalog backfill queued | tracks={} | playlists={} | artists={}",
          result.tracks(),
          result.playlists(),
          result.artists());
    } catch (RuntimeException e) {
      log.error("Catalog backfill failed; restart with it enabled to run it again", e);
    }
  }
}
