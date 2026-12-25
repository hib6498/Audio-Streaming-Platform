package org.hib6498.auth_microservice.audio_client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {
  /** A clock the test moves by hand. */
  static final class TestClock extends Clock {
    final AtomicReference<Instant> now =
        new AtomicReference<>(Instant.parse("2026-12-17T12:00:00Z"));

    @Override
    public ZoneId getZone() {
      return ZoneId.of("UTC");
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now.get();
    }

    void advance(Duration by) {
      now.set(now.get().plus(by));
    }
  }

  private final TestClock clock = new TestClock();
  private final LoginThrottle throttle = new LoginThrottle(clock, 3, Duration.ofMinutes(5));

  private void failTimes(String source, int times) {
    for (int i = 0; i < times; i++) {
      throttle.checkAllowed(source);
      throttle.failed(source);
    }
  }

  @Test
  void failures_below_the_limit_are_allowed() {
    failTimes("10.0.0.1", 3);

    // the third failure was allowed to happen; it is the fourth attempt that is refused
    assertThatThrownBy(() -> throttle.checkAllowed("10.0.0.1"))
        .isInstanceOf(TooManyRequestsException.class);
  }

  @Test
  void two_failures_leave_the_door_open() {
    failTimes("10.0.0.1", 2);

    assertThatCode(() -> throttle.checkAllowed("10.0.0.1")).doesNotThrowAnyException();
  }

  @Test
  void the_refusal_says_how_long_to_wait_counted_from_the_first_failure() {
    throttle.failed("10.0.0.1");
    clock.advance(Duration.ofMinutes(1));
    throttle.failed("10.0.0.1");
    throttle.failed("10.0.0.1");

    assertThatThrownBy(() -> throttle.checkAllowed("10.0.0.1"))
        .isInstanceOfSatisfying(
            TooManyRequestsException.class,
            e -> assertThat(e.getRetryAfter()).isEqualTo(Duration.ofMinutes(4)));
  }

  @Test
  void the_door_opens_again_when_the_window_has_passed() {
    failTimes("10.0.0.1", 3);

    clock.advance(Duration.ofMinutes(5));

    assertThatCode(() -> throttle.checkAllowed("10.0.0.1")).doesNotThrowAnyException();
  }

  @Test
  void a_success_clears_the_failures() {
    failTimes("10.0.0.1", 2);
    throttle.succeeded("10.0.0.1");
    failTimes("10.0.0.1", 2);

    assertThatCode(() -> throttle.checkAllowed("10.0.0.1")).doesNotThrowAnyException();
  }

  @Test
  void one_address_being_refused_does_not_affect_another() {
    failTimes("10.0.0.1", 3);

    assertThatCode(() -> throttle.checkAllowed("10.0.0.2")).doesNotThrowAnyException();
  }

  @Test
  void settings_that_make_no_sense_stop_the_start_up() {
    assertThatThrownBy(() -> new LoginThrottle(clock, 0, Duration.ofMinutes(5)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LoginThrottle(clock, 3, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
