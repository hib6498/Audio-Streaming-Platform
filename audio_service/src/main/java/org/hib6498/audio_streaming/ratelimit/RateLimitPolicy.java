package org.hib6498.audio_streaming.ratelimit;

import java.time.Duration;

/** Allows {@code capacity} requests, refilled evenly over {@code period}. */
public record RateLimitPolicy(
    String name, int capacity, Duration period, OnRedisFailure onRedisFailure) {

  public enum OnRedisFailure {
    ALLOW,
    /** Each instance counts on its own, so the effective limit grows with the instance count. */
    LIMIT_LOCALLY
  }

  public RateLimitPolicy {
    if (capacity < 1 || period.isZero() || period.isNegative()) {
      throw new IllegalArgumentException("Rate limit " + name + " needs a capacity and a period");
    }
  }
}
