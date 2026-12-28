package org.hib6498.audio_streaming.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class ResponseCacheTest {
  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  private final ResponseCache cache =
      new ResponseCache(
          redis,
          JsonMapper.builder().build(),
          new SimpleMeterRegistry(),
          Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
          true);

  @Test
  void without_redis_the_response_is_loaded_and_redis_is_left_alone_for_a_while() {
    when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));

    assertThat(load("first")).isEqualTo("first");
    assertThat(load("second")).isEqualTo("second");

    verify(redis, times(1)).opsForValue();
  }

  @Test
  void a_failed_invalidation_does_not_fail_the_write() {
    when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));

    cache.invalidate(Generation.TRACKS);
  }

  @Test
  void requests_that_miss_together_share_one_load() throws Exception {
    emptyRedis();
    var release = new CountDownLatch(1);
    var loads = new AtomicInteger();
    Supplier<String> slow =
        () -> {
          loads.incrementAndGet();
          awaitQuietly(release);
          return "loaded";
        };

    var first = CompletableFuture.supplyAsync(() -> load(slow));
    await().until(() -> loads.get() == 1);
    var second = new CompletableFuture<String>();
    var waiting = new Thread(() -> second.complete(load(slow)));
    waiting.start();
    await().until(() -> waiting.getState() == Thread.State.TIMED_WAITING);
    release.countDown();

    assertThat(first.get()).isEqualTo("loaded");
    assertThat(second.get()).isEqualTo("loaded");
    assertThat(loads).hasValue(1);
  }

  @Test
  void a_failed_load_is_not_shared_with_later_requests() {
    emptyRedis();

    assertThatThrownBy(
            () ->
                load(
                    () -> {
                      throw new IllegalStateException("boom");
                    }))
        .hasMessage("boom");

    assertThat(load("next")).isEqualTo("next");
  }

  @SuppressWarnings("unchecked")
  private void emptyRedis() {
    ValueOperations<String, String> values = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    when(values.multiGet(List.of("ripple:gen:tracks"))).thenReturn(Arrays.asList((String) null));
  }

  private static void awaitQuietly(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private String load(String value) {
    return load(() -> value);
  }

  private String load(Supplier<String> loader) {
    return cache.get(
        "test",
        "key",
        Duration.ofMinutes(1),
        Set.of(Generation.TRACKS),
        new TypeReference<String>() {},
        loader);
  }
}
