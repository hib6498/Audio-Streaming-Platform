package org.hib6498.audio_streaming.search;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A fixed one-minute window per caller, held in memory, so each instance counts on its own. All
 * counts are dropped when the window moves, which keeps the map from growing without bound.
 */
@Component
public class SearchRateLimiter {
  private final Clock clock;
  private final int perMinute;
  private final Map<String, Integer> counts = new HashMap<>();
  private long window;

  public SearchRateLimiter(
      Clock clock, @Value("${search.rate-limit-per-minute:120}") int perMinute) {
    this.clock = clock;
    this.perMinute = perMinute;
  }

  synchronized void acquire(String caller) {
    long now = clock.millis() / 60_000;
    if (now != window) {
      window = now;
      counts.clear();
    }
    if (counts.merge(caller, 1, Integer::sum) > perMinute) {
      throw new ApiException(ErrorCode.RATE_LIMITED, "Too many searches. Try again in a minute.");
    }
  }
}
