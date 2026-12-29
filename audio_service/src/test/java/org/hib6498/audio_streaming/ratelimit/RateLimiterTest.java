package org.hib6498.audio_streaming.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.hib6498.common.ratelimit.LocalRateLimiter;
import org.hib6498.common.ratelimit.RateLimitDecision;
import org.hib6498.common.ratelimit.RateLimitPolicy;
import org.hib6498.common.ratelimit.RateLimitPolicy.OnRedisFailure;
import org.hib6498.common.ratelimit.RateLimiter;
import org.junit.jupiter.api.Test;

class RateLimiterTest {
  private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
  private final RateLimiter limiter =
      new RateLimiter(
          (policy, subject) -> {
            throw new IllegalStateException("Redis is down");
          },
          new LocalRateLimiter(clock),
          new SimpleMeterRegistry());

  @Test
  void a_policy_that_allows_on_failure_never_rejects_without_redis() {
    var policy = policy(OnRedisFailure.ALLOW);

    for (int i = 0; i < 5; i++) {
      assertThat(limiter.consume(policy, "user:1").allowed()).isTrue();
    }
  }

  @Test
  void a_policy_that_limits_locally_still_rejects_without_redis() {
    var policy = policy(OnRedisFailure.LIMIT_LOCALLY);

    assertThat(limiter.consume(policy, "user:1").allowed()).isTrue();
    assertThat(limiter.consume(policy, "user:1").allowed()).isTrue();
    RateLimitDecision third = limiter.consume(policy, "user:1");

    assertThat(third.allowed()).isFalse();
    assertThat(third.retryAfter()).isEqualTo(Duration.ofSeconds(30));
    assertThat(limiter.consume(policy, "user:2").allowed()).isTrue();
  }

  private static RateLimitPolicy policy(OnRedisFailure onFailure) {
    return new RateLimitPolicy("test", 2, Duration.ofMinutes(1), onFailure);
  }
}
