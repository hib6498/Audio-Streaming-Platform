package org.hib6498.engagement.likes;

import java.util.List;
import java.util.Set;
import org.hib6498.engagement.api.PageParams;
import org.hib6498.engagement.api.PageResponse;
import org.hib6498.engagement.catalog.CatalogService;
import org.hib6498.engagement.counters.TrackCounters;
import org.hib6498.engagement.exceptions.ApiException;
import org.hib6498.engagement.exceptions.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LikeService {
  private final LikeRepository likes;
  private final CatalogService catalog;
  private final TrackCounters counters;

  public LikeService(LikeRepository likes, CatalogService catalog, TrackCounters counters) {
    this.likes = likes;
    this.catalog = catalog;
    this.counters = counters;
  }

  @Transactional
  public void like(long userId, long trackId) {
    if (!catalog.holdTrack(trackId)) {
      throw new ApiException(ErrorCode.TRACK_NOT_FOUND, "The track was not found.");
    }
    if (likes.add(userId, trackId)) counters.addLike(trackId);
  }

  @Transactional
  public void unlike(long userId, long trackId) {
    if (likes.remove(userId, trackId)) counters.removeLike(trackId);
  }

  /** Which of {@code trackIds} the user likes. */
  public Set<Long> likedAmong(long userId, List<Long> trackIds) {
    return likes.likedAmong(userId, trackIds);
  }

  @Transactional(readOnly = true)
  public PageResponse<Long> likedTracks(long userId, PageParams params) {
    long total = likes.countLikedBy(userId);
    List<Long> ids = likes.likedBy(userId, params.size(), (long) params.page() * params.size());
    int pages = (int) ((total + params.size() - 1) / params.size());
    return new PageResponse<>(ids, params.page(), params.size(), total, pages);
  }
}
