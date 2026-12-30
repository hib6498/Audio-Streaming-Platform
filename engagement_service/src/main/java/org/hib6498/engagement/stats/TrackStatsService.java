package org.hib6498.engagement.stats;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hib6498.engagement.counters.Counts;
import org.hib6498.engagement.counters.TrackCounters;
import org.hib6498.engagement.likes.LikeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TrackStatsService {
  private final TrackCounters counters;
  private final LikeService likes;

  public TrackStatsService(TrackCounters counters, LikeService likes) {
    this.counters = counters;
    this.likes = likes;
  }

  /** One entry per id asked for, in that order; an unknown track simply has zeros. */
  @Transactional(readOnly = true)
  public List<TrackStats> stats(List<Long> trackIds, Long callerId) {
    if (trackIds.isEmpty()) return List.of();
    Map<Long, Counts> counts = counters.of(trackIds);
    Set<Long> liked = callerId == null ? Set.of() : likes.likedAmong(callerId, trackIds);
    return trackIds.stream()
        .map(
            id -> {
              Counts c = counts.getOrDefault(id, Counts.NONE);
              return new TrackStats(id, c.likes(), c.plays(), liked.contains(id));
            })
        .toList();
  }
}
