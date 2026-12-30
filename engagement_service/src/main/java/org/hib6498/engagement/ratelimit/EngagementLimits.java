package org.hib6498.engagement.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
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

  private final RateLimitPolicy play;
  private final RateLimitPolicy repeatPlay;

  public EngagementLimits(
      RateLimiter limiter,
      @Value("${rate-limit.enabled:true}") boolean enabled,
      @Value("${rate-limit.like.capacity:60}") int likes,
      @Value("${rate-limit.like.period:1m}") Duration likePeriod,
      @Value("${rate-limit.play.capacity:120}") int plays,
      @Value("${rate-limit.play.period:1m}") Duration playPeriod,
      @Value("${rate-limit.repeat-play.capacity:10}") int repeats,
      @Value("${rate-limit.repeat-play.period:10m}") Duration repeatPeriod) {
    // plays can be sent without a login, so they stay limited even without Redis
    this.play = new RateLimitPolicy("play", plays, playPeriod, OnRedisFailure.LIMIT_LOCALLY);
    this.repeatPlay =
        new RateLimitPolicy("repeat-play", repeats, repeatPeriod, OnRedisFailure.LIMIT_LOCALLY);
    this.limiter = limiter;
    this.enabled = enabled;
    // liking stays available if Redis is down: repeats are harmless
    this.like = new RateLimitPolicy("like", likes, likePeriod, OnRedisFailure.ALLOW);
  }

  public void like(long userId) {
    check(like, "user:" + userId);
  }

  /**
   * @param userId the caller, or null if anonymous
   * @param address only the caller's own if the server trusts the forwarded headers of its proxy
   */
  public void play(Long userId, String address, long trackId) {
    String caller = userId != null ? "user:" + userId : "ip:" + hashed(address);
    check(play, caller);
    check(repeatPlay, caller + ":track:" + trackId);
  }

  private void check(RateLimitPolicy policy, String subject) {
    if (!enabled) return;
    RateLimitDecision decision = limiter.consume(policy, subject);
    if (!decision.allowed()) throw new TooManyRequestsException(decision.retryAfter());
  }

  // addresses are personal data, and nothing needs them in readable form
  private static String hashed(String address) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(address.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
