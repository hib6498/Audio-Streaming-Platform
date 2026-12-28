package org.hib6498.audio_streaming.cache;

import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.hib6498.audio_streaming.utils.AfterCommit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps responses in Redis. It is never needed for a correct answer: whenever Redis or a stored
 * value cannot be used, the response is loaded as if there were no cache.
 *
 * <p>Entries are never deleted one by one. Each key carries the counters of the groups it depends
 * on, so raising a counter leaves the old entries unreachable until they expire.
 */
@Component
public class ResponseCache {
  private static final Logger log = LoggerFactory.getLogger(ResponseCache.class);
  private static final int CACHED_PAGES = 5;
  private static final Duration PAUSE_AFTER_FAILURE = Duration.ofSeconds(5);
  // the version changes when a response changes shape, so that old entries are not read back
  private static final String ENTRY_PREFIX = "ripple:cache:v1:";
  private static final String GENERATION_PREFIX = "ripple:gen:";

  private final StringRedisTemplate redis;
  private final JsonMapper json;
  private final MeterRegistry meters;
  private final Clock clock;
  private final boolean enabled;
  private final AtomicBoolean failing = new AtomicBoolean();
  private volatile Instant pausedUntil = Instant.MIN;

  public ResponseCache(
      StringRedisTemplate redis,
      JsonMapper json,
      MeterRegistry meters,
      Clock clock,
      @Value("${cache.enabled:true}") boolean enabled) {
    this.redis = redis;
    this.json = json;
    this.meters = meters;
    this.clock = clock;
    this.enabled = enabled;
  }

  /**
   * The stored response, or else what {@code loader} returns, which is then stored. Only use this
   * for responses that are the same for every caller. Exceptions from the loader are passed on and
   * nothing is stored.
   *
   * @param name the kind of response
   * @param key whatever tells responses of one kind apart, such as a page number
   */
  public <T> T get(
      String name,
      String key,
      Duration ttl,
      Set<Generation> dependsOn,
      TypeReference<T> type,
      Supplier<T> loader) {
    if (!enabled || clock.instant().isBefore(pausedUntil)) return loader.get();

    String entry;
    String stored;
    try {
      // read before loading: data read before a write then stays under the old generation
      entry = ENTRY_PREFIX + name + ':' + generations(dependsOn) + ':' + hash(key);
      stored = redis.opsForValue().get(entry);
      recovered();
    } catch (RuntimeException e) {
      failed(name, e);
      return loader.get();
    }

    if (stored != null) {
      try {
        T value = json.readValue(stored, type);
        count(name, "hit");
        return value;
      } catch (RuntimeException e) {
        log.warn("Unreadable cache entry for {}, loading it again", name, e);
        count(name, "error");
      }
    }

    T value = loader.get();
    count(name, "miss");
    if (value != null) {
      try {
        redis.opsForValue().set(entry, json.writeValueAsString(value), ttl);
      } catch (RuntimeException e) {
        failed(name, e);
      }
    }
    return value;
  }

  /**
   * Like {@link #get}, for one page of a list. Only the first pages are kept: they are the ones
   * asked for again and again, and there is no end to the later ones.
   */
  public <T> T getPage(
      String name,
      String key,
      int page,
      int size,
      Duration ttl,
      Set<Generation> dependsOn,
      TypeReference<T> type,
      Supplier<T> loader) {
    if (page >= CACHED_PAGES) return loader.get();
    return get(name, key + '|' + page + '|' + size, ttl, dependsOn, type, loader);
  }

  /**
   * Makes every response that depends on these groups out of date. Inside a transaction this waits
   * for the commit, as a response loaded before it would still show the old data.
   *
   * <p>This happens even when caching is switched off here, as another instance may have it on.
   */
  public void invalidate(Generation... changed) {
    List<Generation> groups = List.of(changed);
    // tried even while reads are paused: a missed invalidation leaves old data until it expires
    AfterCommit.run(
        () -> {
          for (Generation group : groups) {
            try {
              redis.opsForValue().increment(counterKey(group));
            } catch (RuntimeException e) {
              // the write has already committed, so it must not be reported as failed
              log.warn("Could not invalidate cached {}", group, e);
              count("invalidation", "error");
            }
          }
        });
  }

  private String generations(Set<Generation> dependsOn) {
    List<String> counters =
        redis
            .opsForValue()
            .multiGet(dependsOn.stream().sorted().map(ResponseCache::counterKey).toList());
    return counters.stream()
        .map(counter -> counter == null ? "0" : counter)
        .collect(Collectors.joining("."));
  }

  private static String counterKey(Generation group) {
    return GENERATION_PREFIX + group.name().toLowerCase(java.util.Locale.ROOT);
  }

  // keys hold what callers typed, so they are hashed to bound their length
  private static String hash(String key) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private void failed(String name, RuntimeException e) {
    pausedUntil = clock.instant().plus(PAUSE_AFTER_FAILURE);
    count(name, "error");
    // once per outage, not once per request
    if (failing.compareAndSet(false, true)) {
      log.warn("The response cache cannot use Redis", e);
    }
  }

  private void recovered() {
    if (failing.compareAndSet(true, false)) {
      log.info("The response cache is using Redis again");
    }
  }

  private void count(String name, String result) {
    meters.counter("response.cache", "cache", name, "result", result).increment();
  }
}
