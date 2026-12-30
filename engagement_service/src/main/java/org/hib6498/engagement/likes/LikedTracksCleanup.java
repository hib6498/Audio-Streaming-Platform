package org.hib6498.engagement.likes;

import org.hib6498.engagement.catalog.TrackDeleted;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
public class LikedTracksCleanup {
  private final LikeRepository likes;

  public LikedTracksCleanup(LikeRepository likes) {
    this.likes = likes;
  }

  /** Runs in the transaction that marks the track deleted. */
  @Order(1)
  @EventListener
  public void onTrackDeleted(TrackDeleted event) {
    likes.removeTrack(event.trackId());
  }
}
