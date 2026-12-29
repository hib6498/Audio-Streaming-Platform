package org.hib6498.audio_streaming.ratelimit;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import org.hib6498.audio_streaming.exceptions.TooManyRequestsException;
import org.hib6498.common.ratelimit.LocalRateLimiter;
import org.hib6498.common.ratelimit.RateLimiter;
import org.junit.jupiter.api.Test;

class AudioLimitsTest {
  private final LocalRateLimiter counts = new LocalRateLimiter(Clock.systemUTC());
  private final RateLimiter limiter =
      new RateLimiter(counts::tryConsume, counts, new SimpleMeterRegistry());

  @Test
  void each_user_and_each_anonymous_address_has_a_limit_of_its_own() {
    AudioLimits limits = limits(true);

    limits.search(1L, "10.0.0.1");

    assertThatThrownBy(() -> limits.search(1L, "10.0.0.2"))
        .isInstanceOf(TooManyRequestsException.class);
    assertThatCode(() -> limits.search(2L, "10.0.0.1")).doesNotThrowAnyException();
    assertThatCode(() -> limits.search(null, "10.0.0.1")).doesNotThrowAnyException();
    assertThatThrownBy(() -> limits.search(null, "10.0.0.1"))
        .isInstanceOf(TooManyRequestsException.class);
  }

  @Test
  void nothing_is_limited_when_switched_off() {
    AudioLimits limits = limits(false);

    limits.upload(1L);

    assertThatCode(() -> limits.upload(1L)).doesNotThrowAnyException();
  }

  private AudioLimits limits(boolean enabled) {
    Duration minute = Duration.ofMinutes(1);
    return new AudioLimits(limiter, enabled, 1, minute, 1, minute, 1, minute, 1, minute);
  }
}
