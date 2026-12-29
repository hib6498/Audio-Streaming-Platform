package org.hib6498.engagement.catalog;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {
  private final CatalogRepository catalog;
  private final ApplicationEventPublisher events;

  public CatalogService(CatalogRepository catalog, ApplicationEventPublisher events) {
    this.catalog = catalog;
    this.events = events;
  }

  /** Marks the track deleted and lets every module drop what it keeps about it, all or nothing. */
  @Transactional
  public void trackDeleted(long trackId) {
    catalog.deleted(CatalogType.TRACK, trackId);
    events.publishEvent(new TrackDeleted(trackId));
  }

  /** True if the track exists; it then cannot be deleted before the caller's transaction ends. */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean holdTrack(long trackId) {
    return catalog.lockPresent(CatalogType.TRACK, trackId);
  }
}
