package org.hib6498.engagement.likes;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hib6498.engagement.api.PageParams;
import org.hib6498.engagement.api.PageResponse;
import org.hib6498.engagement.catalog.CatalogService;
import org.hib6498.engagement.exceptions.ApiException;
import org.hib6498.engagement.exceptions.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LikeService {
  private final LikeRepository likes;
  private final CatalogService catalog;

  public LikeService(LikeRepository likes, CatalogService catalog) {
    this.likes = likes;
    this.catalog = catalog;
  }

  @Transactional
  public void like(long userId, long trackId) {
    if (!catalog.holdTrack(trackId)) {
      throw new ApiException(ErrorCode.TRACK_NOT_FOUND, "The track was not found.");
    }
    if (likes.add(userId, trackId)) likes.increment(trackId);
  }

  @Transactional
  public void unlike(long userId, long trackId) {
    if (likes.remove(userId, trackId)) likes.decrement(trackId);
  }

  /** One entry per id asked for, in that order; an unknown track simply has no likes. */
  @Transactional(readOnly = true)
  public List<TrackStats> stats(List<Long> trackIds, Long callerId) {
    if (trackIds.isEmpty()) return List.of();
    Map<Long, Long> counts = likes.counts(trackIds);
    Set<Long> liked = callerId == null ? Set.of() : likes.likedAmong(callerId, trackIds);
    return trackIds.stream()
        .map(id -> new TrackStats(id, counts.getOrDefault(id, 0L), liked.contains(id)))
        .toList();
  }

  @Transactional(readOnly = true)
  public PageResponse<Long> likedTracks(long userId, PageParams params) {
    long total = likes.countLikedBy(userId);
    List<Long> ids = likes.likedBy(userId, params.size(), (long) params.page() * params.size());
    int pages = (int) ((total + params.size() - 1) / params.size());
    return new PageResponse<>(ids, params.page(), params.size(), total, pages);
  }
}
