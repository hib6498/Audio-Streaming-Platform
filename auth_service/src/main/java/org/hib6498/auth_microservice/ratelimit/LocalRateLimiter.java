package org.hib6498.auth_microservice.ratelimit;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class LocalRateLimiter {
  // callers choose their own subjects (addresses, usernames), so the map must not grow forever
  static final int MAX_BUCKETS = 10_000;

  private final TimeMeter time;
  private final Map<String, Bucket> buckets =
      new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
          return size() > MAX_BUCKETS;
        }
      };

  public LocalRateLimiter(Clock clock) {
    this.time =
        new TimeMeter() {
          @Override
          public long currentTimeNanos() {
            return Duration.ofMillis(clock.millis()).toNanos();
          }

          @Override
          public boolean isWallClockBased() {
            return true;
          }
        };
  }

  public RateLimitDecision tryConsume(RateLimitPolicy policy, String subject) {
    ConsumptionProbe probe = bucket(policy, subject).tryConsumeAndReturnRemaining(1);
    return probe.isConsumed()
        ? RateLimitDecision.allow()
        : RateLimitDecision.reject(Duration.ofNanos(probe.getNanosToWaitForRefill()));
  }

  private synchronized Bucket bucket(RateLimitPolicy policy, String subject) {
    return buckets.computeIfAbsent(
        policy.name() + ':' + subject,
        key ->
            Bucket.builder()
                .addLimit(
                    limit ->
                        limit
                            .capacity(policy.capacity())
                            .refillGreedy(policy.capacity(), policy.period()))
                .withCustomTimePrecision(time)
                .build());
  }
}
