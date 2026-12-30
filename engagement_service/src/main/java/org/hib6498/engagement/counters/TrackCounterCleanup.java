package org.hib6498.engagement.counters;

import org.hib6498.engagement.catalog.TrackDeleted;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
public class TrackCounterCleanup {
  private final TrackCounters counters;

  public TrackCounterCleanup(TrackCounters counters) {
    this.counters = counters;
  }

  // last: a count in progress holds play rows, and finishes before their removal lets us get here
  @Order(2)
  @EventListener
  public void onTrackDeleted(TrackDeleted event) {
    counters.remove(event.trackId());
  }
}
