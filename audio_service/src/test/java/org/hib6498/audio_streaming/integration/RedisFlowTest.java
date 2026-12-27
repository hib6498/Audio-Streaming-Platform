package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisFlowTest extends AbstractIntegrationTest {
  @Autowired StringRedisTemplate redis;

  @Test
  void a_value_can_be_written_and_read_back() {
    String key = "test:" + UUID.randomUUID();

    redis.opsForValue().set(key, "value", Duration.ofMinutes(1));

    assertThat(redis.opsForValue().get(key)).isEqualTo("value");
  }
}
