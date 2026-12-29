package org.hib6498.auth_microservice.ratelimit;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.hib6498.common.ratelimit.LocalRateLimiter;
import org.hib6498.common.ratelimit.RateLimiter;
import org.junit.jupiter.api.Test;

class AuthLimitsTest {
  private final LocalRateLimiter counts = new LocalRateLimiter(Clock.systemUTC());
  private final RateLimiter limiter =
      new RateLimiter(counts::tryConsume, counts, new SimpleMeterRegistry());
  private final Duration minute = Duration.ofMinutes(1);
  // two logins for each account, a hundred for each address
  private final AuthLimits limits =
      new AuthLimits(
          limiter, true, 100, minute, 2, minute, 1, minute, 1, minute, 1, minute);

  @Test
  void logins_are_limited_for_one_account_from_one_address() {
    limits.login("10.0.0.1", "ana");
    limits.login("10.0.0.1", " ANA ");

    assertThatThrownBy(() -> limits.login("10.0.0.1", "ana"))
        .isInstanceOf(TooManyRequestsException.class);
    assertThatCode(() -> limits.login("10.0.0.1", "ben")).doesNotThrowAnyException();
    assertThatCode(() -> limits.login("10.0.0.2", "ana")).doesNotThrowAnyException();
  }

  @Test
  void a_login_without_a_username_is_still_counted() {
    limits.login("10.0.0.3", null);
    limits.login("10.0.0.3", null);

    assertThatThrownBy(() -> limits.login("10.0.0.3", null))
        .isInstanceOf(TooManyRequestsException.class);
  }
}
