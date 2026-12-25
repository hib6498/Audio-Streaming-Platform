package org.hib6498.audio_streaming.search;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.junit.jupiter.api.Test;

class SearchRateLimiterTest {
  private final Clock clock = mock(Clock.class);
  private final SearchRateLimiter limiter = new SearchRateLimiter(clock, 2);

  @Test
  void the_limit_is_per_caller_and_resets_with_the_next_minute() {
    when(clock.millis()).thenReturn(60_000L);
    limiter.acquire("user:7");
    limiter.acquire("user:7");

    assertThatThrownBy(() -> limiter.acquire("user:7")).isInstanceOf(ApiException.class);
    assertThatCode(() -> limiter.acquire("ip:10.0.0.1")).doesNotThrowAnyException();

    when(clock.millis()).thenReturn(120_000L);
    assertThatCode(() -> limiter.acquire("user:7")).doesNotThrowAnyException();
  }
}
