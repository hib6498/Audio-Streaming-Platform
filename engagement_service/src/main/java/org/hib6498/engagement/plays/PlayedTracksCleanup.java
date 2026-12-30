package org.hib6498.engagement.plays;

import org.hib6498.engagement.catalog.TrackDeleted;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
public class PlayedTracksCleanup {
  private final PlayRepository plays;

  public PlayedTracksCleanup(PlayRepository plays) {
    this.plays = plays;
  }

  @Order(1)
  @EventListener
  public void onTrackDeleted(TrackDeleted event) {
    plays.removeTrack(event.trackId());
  }
}
