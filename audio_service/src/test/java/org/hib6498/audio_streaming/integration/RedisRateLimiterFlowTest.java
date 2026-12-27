package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.hib6498.audio_streaming.ratelimit.RateLimitDecision;
import org.hib6498.audio_streaming.ratelimit.RateLimitPolicy;
import org.hib6498.audio_streaming.ratelimit.RateLimitPolicy.OnRedisFailure;
import org.hib6498.audio_streaming.ratelimit.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

class RedisRateLimiterFlowTest extends AbstractIntegrationTest {
  @Autowired LettuceConnectionFactory connectionFactory;

  @Test
  void two_instances_share_one_limit() {
    var first = limiter();
    var second = limiter();
    var policy = new RateLimitPolicy("test", 2, Duration.ofMinutes(1), OnRedisFailure.ALLOW);
    String subject = UUID.randomUUID().toString();

    assertThat(first.tryConsume(policy, subject).allowed()).isTrue();
    assertThat(second.tryConsume(policy, subject).allowed()).isTrue();
    RateLimitDecision third = first.tryConsume(policy, subject);

    assertThat(third.allowed()).isFalse();
    assertThat(third.retryAfter()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(30));
  }

  private RedisRateLimiter limiter() {
    return new RedisRateLimiter(
        connectionFactory, Clock.systemUTC(), "test", Duration.ofSeconds(2));
  }
}
