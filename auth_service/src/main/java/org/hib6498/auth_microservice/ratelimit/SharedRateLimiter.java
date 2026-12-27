package org.hib6498.auth_microservice.ratelimit;

/** Counts across all instances of a service. Throws when the shared store cannot be used. */
public interface SharedRateLimiter {
  RateLimitDecision tryConsume(RateLimitPolicy policy, String subject);
}
