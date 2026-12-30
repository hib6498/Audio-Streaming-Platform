package org.hib6498.engagement.plays;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.hib6498.engagement.api.PageParams;
import org.hib6498.engagement.api.PageResponse;
import org.hib6498.engagement.catalog.CatalogService;
import org.hib6498.engagement.counters.TrackCounters;
import org.hib6498.engagement.exceptions.ApiException;
import org.hib6498.engagement.exceptions.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlayService {
  static final int COUNT_BATCH = 1000;

  private final PlayRepository plays;
  private final CatalogService catalog;
  private final TrackCounters counters;

  public PlayService(PlayRepository plays, CatalogService catalog, TrackCounters counters) {
    this.plays = plays;
    this.catalog = catalog;
    this.counters = counters;
  }

  /** {@code userId} is null for someone who is not logged in. */
  @Transactional
  public void record(Long userId, long trackId, UUID playId) {
    if (!catalog.holdTrack(trackId)) {
      throw new ApiException(ErrorCode.TRACK_NOT_FOUND, "The track was not found.");
    }
    if (plays.add(playId, trackId, userId) && userId != null) plays.remember(userId, trackId);
  }

  /**
   * Adds one batch of waiting plays to the totals; returns how many there were. Counting here
   * instead of on each request keeps a popular track's row from being updated by every listener.
   */
  @Transactional
  public int countNewPlays() {
    List<Long> trackIds = plays.claimUncounted(COUNT_BATCH);
    Map<Long, Long> perTrack = new TreeMap<>();
    trackIds.forEach(id -> perTrack.merge(id, 1L, Long::sum));
    // in id order, so that two instances cannot wait on each other's rows
    perTrack.forEach(counters::addPlays);
    return trackIds.size();
  }

  @Transactional
  public int removeOldEvents(int retentionDays) {
    return plays.removeCountedOlderThan(retentionDays);
  }

  @Transactional(readOnly = true)
  public PageResponse<Long> recentlyPlayed(long userId, PageParams params) {
    long total = plays.countRecentlyPlayed(userId);
    List<Long> ids =
        plays.recentlyPlayed(userId, params.size(), (long) params.page() * params.size());
    int pages = (int) ((total + params.size() - 1) / params.size());
    return new PageResponse<>(ids, params.page(), params.size(), total, pages);
  }
}
