package com.akash.auth_microservice.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;

class StorageHealthIndicatorTest {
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
  }

  private final ObjectStorage storage = mock(ObjectStorage.class);
  private final TestClock clock = new TestClock();

  private StorageHealthIndicator indicator(long timeoutMillis, long cacheMillis) {
    return new StorageHealthIndicator(storage, clock, timeoutMillis, cacheMillis);
  }

  @Test
  void a_store_that_answers_is_up() {
    when(storage.get(any())).thenReturn(Optional.empty());

    assertThat(indicator(1000, 0).health().getStatus()).isEqualTo(Status.UP);
  }

  @Test
  void a_store_that_fails_is_down_and_the_error_text_is_not_in_the_answer() {
    when(storage.get(any()))
        .thenThrow(
            new com.akash.auth_microservice.exceptions.StorageException(
                "secret-internal-detail", null));

    var health = indicator(1000, 0).health();

    assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    assertThat(health.getDetails().toString()).doesNotContain("secret-internal-detail");
  }

  @Test
  void a_store_that_does_not_answer_in_time_is_down_without_waiting_for_it() {
    when(storage.get(any()))
        .thenAnswer(invocation -> {
          Thread.sleep(5000);
          return Optional.empty();
        });

    long started = System.nanoTime();
    var health = indicator(100, 0).health();

    assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
  }

  @Test
  void the_answer_is_kept_for_the_cache_time_and_asked_again_afterwards() {
    when(storage.get(any())).thenReturn(Optional.empty());
    StorageHealthIndicator indicator = indicator(1000, 10_000);

    indicator.health();
    clock.now.set(clock.now.get().plusSeconds(5));
    indicator.health();
    verify(storage, times(1)).get(any());

    clock.now.set(clock.now.get().plusSeconds(6));
    indicator.health();
    verify(storage, times(2)).get(any());
  }
}
