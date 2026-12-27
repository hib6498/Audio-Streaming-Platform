package org.hib6498.auth_microservice.ratelimit;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class RateLimiter {
  private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

  private final SharedRateLimiter shared;
  private final LocalRateLimiter local;
  private final MeterRegistry meters;
  private final AtomicBoolean sharedFailing = new AtomicBoolean();

  public RateLimiter(SharedRateLimiter shared, LocalRateLimiter local, MeterRegistry meters) {
    this.shared = shared;
    this.local = local;
    this.meters = meters;
  }

  /**
   * @param subject who is being limited, such as a user or an address
   */
  public RateLimitDecision consume(RateLimitPolicy policy, String subject) {
    RateLimitDecision decision = decide(policy, subject);
    if (!decision.allowed()) {
      meters.counter("ratelimit.rejected", "policy", policy.name()).increment();
    }
    return decision;
  }

  private RateLimitDecision decide(RateLimitPolicy policy, String subject) {
    try {
      RateLimitDecision decision = shared.tryConsume(policy, subject);
      if (sharedFailing.compareAndSet(true, false)) {
        log.info("Rate limiting is using Redis again");
      }
      return decision;
    } catch (RuntimeException e) {
      meters.counter("ratelimit.redis.failures", "policy", policy.name()).increment();
      // once per outage, not once per request
      if (sharedFailing.compareAndSet(false, true)) {
        log.warn("Rate limiting cannot use Redis", e);
      }
      return switch (policy.onRedisFailure()) {
        case ALLOW -> RateLimitDecision.allow();
        case LIMIT_LOCALLY -> local.tryConsume(policy, subject);
      };
    }
  }
}
