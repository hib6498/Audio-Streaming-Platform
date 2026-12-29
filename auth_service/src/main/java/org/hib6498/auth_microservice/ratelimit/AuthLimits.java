package org.hib6498.auth_microservice.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.hib6498.common.ratelimit.RateLimitDecision;
import org.hib6498.common.ratelimit.RateLimitPolicy;
import org.hib6498.common.ratelimit.RateLimitPolicy.OnRedisFailure;
import org.hib6498.common.ratelimit.RateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The limits on this service's endpoints. */
@Component
public class AuthLimits {
  private final RateLimiter limiter;
  private final boolean enabled;
  private final RateLimitPolicy loginByAddress;
  private final RateLimitPolicy loginByAccount;
  private final RateLimitPolicy register;
  private final RateLimitPolicy refresh;
  private final RateLimitPolicy imageUpload;

  public AuthLimits(
      RateLimiter limiter,
      @Value("${rate-limit.enabled:true}") boolean enabled,
      @Value("${rate-limit.login-ip.capacity:20}") int addressLogins,
      @Value("${rate-limit.login-ip.period:1m}") Duration addressLoginPeriod,
      @Value("${rate-limit.login-account.capacity:5}") int accountLogins,
      @Value("${rate-limit.login-account.period:1m}") Duration accountLoginPeriod,
      @Value("${rate-limit.register.capacity:20}") int registrations,
      @Value("${rate-limit.register.period:1h}") Duration registrationPeriod,
      @Value("${rate-limit.refresh.capacity:30}") int refreshes,
      @Value("${rate-limit.refresh.period:1m}") Duration refreshPeriod,
      @Value("${rate-limit.image-upload.capacity:10}") int imageUploads,
      @Value("${rate-limit.image-upload.period:1h}") Duration imageUploadPeriod) {
    this.limiter = limiter;
    this.enabled = enabled;
    // guessing passwords and creating accounts must stay limited even without Redis
    this.loginByAddress =
        new RateLimitPolicy(
            "login-ip", addressLogins, addressLoginPeriod, OnRedisFailure.LIMIT_LOCALLY);
    this.loginByAccount =
        new RateLimitPolicy(
            "login-account", accountLogins, accountLoginPeriod, OnRedisFailure.LIMIT_LOCALLY);
    this.register =
        new RateLimitPolicy(
            "register", registrations, registrationPeriod, OnRedisFailure.LIMIT_LOCALLY);
    this.refresh = new RateLimitPolicy("refresh", refreshes, refreshPeriod, OnRedisFailure.ALLOW);
    this.imageUpload =
        new RateLimitPolicy("image-upload", imageUploads, imageUploadPeriod, OnRedisFailure.ALLOW);
  }

  public void login(String address, String username) {
    check(loginByAddress, "ip:" + address);
    // per address and account together: per account alone would let anyone lock a user out
    check(loginByAccount, "account:" + hash(address, username));
  }

  public void register(String address) {
    check(register, "ip:" + address);
  }

  public void refresh(String address) {
    check(refresh, "ip:" + address);
  }

  public void imageUpload(Long userId) {
    check(imageUpload, "user:" + userId);
  }

  private void check(RateLimitPolicy policy, String subject) {
    if (!enabled) return;
    RateLimitDecision decision = limiter.consume(policy, subject);
    if (!decision.allowed()) {
      throw new TooManyRequestsException(
          "Too many attempts. Try again later.", decision.retryAfter());
    }
  }

  // usernames are whatever the caller sends: hashing bounds the key and keeps them out of Redis
  private static String hash(String address, String username) {
    String name = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest((address + '|' + name).getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
