package org.hib6498.audio_streaming.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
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

  private String load(String value) {
    return cache.get(
        "test",
        "key",
        Duration.ofMinutes(1),
        Set.of(Generation.TRACKS),
        new TypeReference<String>() {},
        () -> value);
  }
}
