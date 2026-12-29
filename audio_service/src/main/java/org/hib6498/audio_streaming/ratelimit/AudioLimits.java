package org.hib6498.audio_streaming.ratelimit;

import java.time.Duration;
import org.hib6498.audio_streaming.exceptions.TooManyRequestsException;
import org.hib6498.common.ratelimit.RateLimitDecision;
import org.hib6498.common.ratelimit.RateLimitPolicy;
import org.hib6498.common.ratelimit.RateLimitPolicy.OnRedisFailure;
import org.hib6498.common.ratelimit.RateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The limits on this service's endpoints. All of them let requests through when Redis is down:
 * losing search or playback would be worse than going without a limit for a while.
 */
@Component
public class AudioLimits {
  private final RateLimiter limiter;
  private final boolean enabled;
  private final RateLimitPolicy search;
  private final RateLimitPolicy streamUrl;
  private final RateLimitPolicy upload;
  private final RateLimitPolicy imageUpload;

  public AudioLimits(
      RateLimiter limiter,
      @Value("${rate-limit.enabled:true}") boolean enabled,
      @Value("${rate-limit.search.capacity:${search.rate-limit-per-minute:120}}") int searches,
      @Value("${rate-limit.search.period:1m}") Duration searchPeriod,
      @Value("${rate-limit.stream-url.capacity:60}") int streamUrls,
      @Value("${rate-limit.stream-url.period:1m}") Duration streamUrlPeriod,
      @Value("${rate-limit.upload.capacity:20}") int uploads,
      @Value("${rate-limit.upload.period:1h}") Duration uploadPeriod,
      @Value("${rate-limit.image-upload.capacity:10}") int imageUploads,
      @Value("${rate-limit.image-upload.period:1h}") Duration imageUploadPeriod) {
    this.limiter = limiter;
    this.enabled = enabled;
    this.search = policy("search", searches, searchPeriod);
    this.streamUrl = policy("stream-url", streamUrls, streamUrlPeriod);
    this.upload = policy("upload", uploads, uploadPeriod);
    this.imageUpload = policy("image-upload", imageUploads, imageUploadPeriod);
  }

  /**
   * @param userId the caller, or null if anonymous
   * @param address only the caller's own if the server trusts the forwarded headers of its proxy
   */
  public void search(Long userId, String address) {
    check(search, userId, address);
  }

  public void streamUrl(Long userId, String address) {
    check(streamUrl, userId, address);
  }

  public void upload(Long userId) {
    check(upload, userId, null);
  }

  public void imageUpload(Long userId) {
    check(imageUpload, userId, null);
  }

  private void check(RateLimitPolicy policy, Long userId, String address) {
    if (!enabled) return;
    String subject = userId != null ? "user:" + userId : "ip:" + address;
    RateLimitDecision decision = limiter.consume(policy, subject);
    if (!decision.allowed()) throw new TooManyRequestsException(decision.retryAfter());
  }

  private static RateLimitPolicy policy(String name, int capacity, Duration period) {
    return new RateLimitPolicy(name, capacity, period, OnRedisFailure.ALLOW);
  }
}
