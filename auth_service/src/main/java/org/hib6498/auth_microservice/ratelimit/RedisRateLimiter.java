package org.hib6498.auth_microservice.ratelimit;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.stereotype.Component;

@Component
public class RedisRateLimiter implements SharedRateLimiter {
  private static final Duration RECONNECT_PAUSE = Duration.ofSeconds(5);

  private final LettuceConnectionFactory connectionFactory;
  private final Clock clock;
  private final String keyPrefix;
  private final Duration timeout;

  private volatile ProxyManager<String> buckets;
  private Instant nextAttempt = Instant.MIN;

  public RedisRateLimiter(
      LettuceConnectionFactory connectionFactory,
      Clock clock,
      @Value("${spring.application.name}") String service,
      @Value("${spring.data.redis.timeout:200ms}") Duration timeout) {
    this.connectionFactory = connectionFactory;
    this.clock = clock;
    this.keyPrefix = "ripple:rl:v1:" + service + ':';
    this.timeout = timeout;
  }

  @Override
  public RateLimitDecision tryConsume(RateLimitPolicy policy, String subject) {
    // the limit is part of the key, so a changed limit does not inherit a bucket built for the old one
    String key =
        keyPrefix
            + policy.name()
            + ':'
            + policy.capacity()
            + '/'
            + policy.period().toSeconds()
            + ':'
            + subject;
    ConsumptionProbe probe =
        buckets()
            .builder()
            .build(key, () -> configurationFor(policy))
            .tryConsumeAndReturnRemaining(1);
    return probe.isConsumed()
        ? RateLimitDecision.allow()
        : RateLimitDecision.reject(Duration.ofNanos(probe.getNanosToWaitForRefill()));
  }

  private static BucketConfiguration configurationFor(RateLimitPolicy policy) {
    return BucketConfiguration.builder()
        .addLimit(
            limit ->
                limit.capacity(policy.capacity()).refillGreedy(policy.capacity(), policy.period()))
        .build();
  }

  /** Connects on first use, so that the service can start while Redis is down. */
  private ProxyManager<String> buckets() {
    ProxyManager<String> connected = buckets;
    return connected != null ? connected : connect();
  }

  private synchronized ProxyManager<String> connect() {
    if (buckets != null) return buckets;
    // without a pause every request would wait out the connect timeout while Redis is down
    if (clock.instant().isBefore(nextAttempt)) {
      throw new IllegalStateException("Not connected to Redis");
    }
    nextAttempt = clock.instant().plus(RECONNECT_PAUSE);
    RedisClient client = (RedisClient) connectionFactory.getRequiredNativeClient();
    StatefulRedisConnection<String, byte[]> connection =
        client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
    buckets =
        Bucket4jLettuce.casBasedBuilder(connection)
            .expirationAfterWrite(
                ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(
                    Duration.ofSeconds(10)))
            .requestTimeout(timeout)
            .build();
    return buckets;
  }
}
