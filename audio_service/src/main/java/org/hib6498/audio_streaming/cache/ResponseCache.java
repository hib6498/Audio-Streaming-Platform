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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
  private static final Duration LONGEST_WAIT = Duration.ofSeconds(5);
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
  private final ConcurrentMap<String, CompletableFuture<Object>> loading = new ConcurrentHashMap<>();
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

    return loadOnce(name, entry, ttl, loader);
  }

  /**
   * Requests that miss the same entry together share one load, so that an expired or invalidated
   * entry does not send them all to the database. This holds within one instance only. The entry
   * carries the generations, so a request made after a write never joins an older load.
   */
  @SuppressWarnings("unchecked") // an entry is only ever loaded as one type
  private <T> T loadOnce(String name, String entry, Duration ttl, Supplier<T> loader) {
    CompletableFuture<Object> mine = new CompletableFuture<>();
    CompletableFuture<Object> running = loading.putIfAbsent(entry, mine);
    if (running != null) {
      try {
        T value = (T) running.get(LONGEST_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        count(name, "shared");
        return value;
      } catch (ExecutionException | TimeoutException e) {
        // that load failed or is stuck: try for ourselves, and report our own outcome
        count(name, "miss");
        return loader.get();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("Interrupted while waiting for " + name, e);
      }
    }
    try {
      count(name, "miss");
      T value = loader.get();
      store(name, entry, ttl, value);
      mine.complete(value);
      return value;
    } catch (Throwable e) {
      mine.completeExceptionally(e);
      throw e;
    } finally {
      loading.remove(entry, mine);
    }
  }

  private void store(String name, String entry, Duration ttl, Object value) {
    if (value != null) {
      try {
        redis.opsForValue().set(entry, json.writeValueAsString(value), ttl);
      } catch (RuntimeException e) {
        failed(name, e);
      }
    }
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
