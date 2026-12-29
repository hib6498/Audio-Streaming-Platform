package org.hib6498.engagement.ratelimit;

import java.time.Duration;
import org.hib6498.common.ratelimit.RateLimitDecision;
import org.hib6498.common.ratelimit.RateLimitPolicy;
import org.hib6498.common.ratelimit.RateLimitPolicy.OnRedisFailure;
import org.hib6498.common.ratelimit.RateLimiter;
import org.hib6498.engagement.exceptions.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class EngagementLimits {
  private final RateLimiter limiter;
  private final boolean enabled;
  private final RateLimitPolicy like;

  public EngagementLimits(
      RateLimiter limiter,
      @Value("${rate-limit.enabled:true}") boolean enabled,
      @Value("${rate-limit.like.capacity:60}") int likes,
      @Value("${rate-limit.like.period:1m}") Duration likePeriod) {
    this.limiter = limiter;
    this.enabled = enabled;
    // liking stays available if Redis is down: repeats are harmless
    this.like = new RateLimitPolicy("like", likes, likePeriod, OnRedisFailure.ALLOW);
  }

  public void like(long userId) {
    if (!enabled) return;
    RateLimitDecision decision = limiter.consume(like, "user:" + userId);
    if (!decision.allowed()) throw new TooManyRequestsException(decision.retryAfter());
  }
}
