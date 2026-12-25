package org.hib6498.auth_microservice.audio_client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.hib6498.auth_microservice.exceptions.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Limits how often a caller may get the service secret wrong. After {@code max-failures} failures
 * from one address within {@code window}, that address is refused until the window (counted from
 * its first failure) has passed, even with the right secret. A success clears the address.
 *
 * <p>By address, not by client id: counting per id would let anyone lock the real service out by
 * guessing wrong ids. The counts live in memory, in this instance only, so with several instances
 * the limit is per instance; the secret is long and random, and this only has to make guessing
 * impractical. The address is the connection's, so a proxy in front must forward the caller's.
 */
@Component
public class LoginThrottle {
  /** Addresses remembered at most; past this, new ones are not tracked rather than growing. */
  private static final int MAX_TRACKED = 10_000;

  private record Attempts(int failures, Instant since) {}

  private final Clock clock;
  private final int maxFailures;
  private final Duration window;
  private final Map<String, Attempts> attempts = new HashMap<>();

  public LoginThrottle(
      Clock clock,
      @Value("${auth.service-login.max-failures:10}") int maxFailures,
      @Value("${auth.service-login.window:5m}") Duration window) {
    if (maxFailures < 1 || window.isNegative() || window.isZero()) {
      throw new IllegalArgumentException(
          "auth.service-login.max-failures must be at least 1 and auth.service-login.window above zero");
    }
    this.clock = clock;
    this.maxFailures = maxFailures;
    this.window = window;
  }

  /** Throws if this address has used up its failures. */
  public synchronized void checkAllowed(String source) {
    Attempts current = live(source);
    if (current != null && current.failures() >= maxFailures) {
      Duration wait = Duration.between(clock.instant(), current.since().plus(window));
      long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
      throw new TooManyRequestsException(
          "Too many failed attempts. Try again later.", Duration.ofSeconds(seconds));
    }
  }

  public synchronized void failed(String source) {
    Attempts current = live(source);
    if (current != null) {
      attempts.put(source, new Attempts(current.failures() + 1, current.since()));
      return;
    }
    if (attempts.size() >= MAX_TRACKED) {
      attempts.entrySet().removeIf(entry -> expired(entry.getValue()));
      if (attempts.size() >= MAX_TRACKED) return;
    }
    attempts.put(source, new Attempts(1, clock.instant()));
  }

  public synchronized void succeeded(String source) {
    attempts.remove(source);
  }

  private Attempts live(String source) {
    Attempts current = attempts.get(source);
    if (current != null && expired(current)) {
      attempts.remove(source);
      return null;
    }
    return current;
  }

  private boolean expired(Attempts attempt) {
    return !clock.instant().isBefore(attempt.since().plus(window));
  }
}
