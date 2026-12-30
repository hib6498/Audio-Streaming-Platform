package org.hib6498.engagement.stats;

import java.util.List;
import org.hib6498.engagement.exceptions.ApiException;
import org.hib6498.engagement.exceptions.ErrorCode;
import org.hib6498.engagement.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TrackStatsController {
  static final int MAX_IDS = 100;

  private final TrackStatsService stats;

  public TrackStatsController(TrackStatsService stats) {
    this.stats = stats;
  }

  @GetMapping("/tracks/stats")
  public List<TrackStats> stats(
      @RequestParam List<Long> ids, @AuthenticationPrincipal AuthenticatedUser principal) {
    if (ids.size() > MAX_IDS) {
      throw new ApiException(
          ErrorCode.MALFORMED_REQUEST, "'ids' takes at most " + MAX_IDS + " values.");
    }
    return stats.stats(ids, principal == null ? null : principal.userId());
  }
}
