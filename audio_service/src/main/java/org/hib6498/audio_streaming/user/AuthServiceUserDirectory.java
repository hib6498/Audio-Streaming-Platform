package org.hib6498.audio_streaming.user;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * {@link UserDirectory} answered by auth_service's internal endpoints (API contract, section 6).
 *
 * <p>What counts as what:
 *
 * <ul>
 *   <li>A 404 whose body says {@code USER_NOT_FOUND} is an answer: the user does not exist. Any
 *       other 404 means this service is pointed at the wrong place, which is an outage, not an
 *       answer, or every user would suddenly "not exist".
 *   <li>A timeout, a refused connection or a 5xx is tried once more after a short pause, then
 *       becomes {@link AuthUnavailableException}.
 *   <li>A 401 means the service token was refused: it is dropped, a new one is fetched and the call
 *       is repeated at once (once).
 *   <li>Any other 4xx is a configuration problem. It is logged as an error and is not retried.
 * </ul>
 */
@Slf4j
@Component
public class AuthServiceUserDirectory implements UserDirectory {
  private static final int MAX_ATTEMPTS = 2;

  /** The most ids auth_service's lookup accepts in one call. */
  static final int LOOKUP_LIMIT = 100;

  private static final int MAX_LOGGED_BODY = 500;

  private final RestClient client;
  private final TokenManager tokens;
  private final Duration retryBackoff;

  public AuthServiceUserDirectory(
      @Qualifier("authRestClient") RestClient client,
      TokenManager tokens,
      AuthClientProperties properties) {
    this.client = client;
    this.tokens = tokens;
    this.retryBackoff = properties.retryBackoff();
  }

  @Override
  public Optional<UserSnapshot> find(long userId) {
    Optional<UserSnapshot> answer =
        call(
            "user " + userId,
            token -> {
              try {
                UserSnapshot body =
                    client
                        .get()
                        .uri("/internal/users/{id}", userId)
                        .headers(headers -> headers.setBearerAuth(token))
                        .retrieve()
                        .body(UserSnapshot.class);
                if (body == null) {
                  // a 200 with nothing in it is not "no such user": that is a 404 with a code
                  throw new AuthUnavailableException("auth_service answered with no user record.");
                }
                return Optional.of(body);
              } catch (HttpClientErrorException.NotFound e) {
                if (saysUserNotFound(e)) return Optional.<UserSnapshot>empty();
                throw e; // a 404 from the wrong place: handled as a misconfiguration
              }
            });
    if (answer.isPresent() && !answer.get().isStorable()) {
      throw new AuthUnavailableException("auth_service sent a user record that cannot be stored.");
    }
    return answer;
  }

  @Override
  public List<UserSnapshot> findAll(Collection<Long> userIds) {
    List<Long> ids = new ArrayList<>(new LinkedHashSet<>(userIds));
    List<UserSnapshot> found = new ArrayList<>();
    for (int from = 0; from < ids.size(); from += LOOKUP_LIMIT) {
      List<Long> chunk = ids.subList(from, Math.min(ids.size(), from + LOOKUP_LIMIT));
      LookupResponse response =
          call(
              "a lookup of " + chunk.size() + " users",
              token ->
                  client
                      .post()
                      .uri("/internal/users/lookup")
                      .headers(headers -> headers.setBearerAuth(token))
                      .body(Map.of("ids", chunk))
                      .retrieve()
                      .body(LookupResponse.class));
      if (response == null || response.users() == null) {
        throw new AuthUnavailableException("auth_service answered a lookup with no users field.");
      }
      found.addAll(storable(response.users()));
    }
    return found;
  }

  @Override
  public Page list(long afterId, int limit) {
    PageResponse response =
        call(
            "a page of users after " + afterId,
            token ->
                client
                    .get()
                    .uri("/internal/users?afterId={afterId}&limit={limit}", afterId, limit)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(PageResponse.class));
    if (response == null || response.users() == null) {
      throw new AuthUnavailableException("auth_service answered a user page with no users field.");
    }
    return new Page(storable(response.users()), response.nextAfterId());
  }

  // ---------------------------------------------------------------- the call

  private <T> T call(String what, Function<String, T> request) {
    AuthUnavailableException last = null;
    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
      // No token means no login either: the manager has its own back-off, so no retry here.
      String token = tokens.getToken();
      boolean pause = true;
      try {
        return request.apply(token);
      } catch (RestClientResponseException e) {
        HttpStatusCode status = e.getStatusCode();
        if (status.value() == 401) {
          tokens.rejected(token);
          pause = false;
          last = unavailable(what, "auth_service refused the service token", e);
        } else if (status.is5xxServerError()) {
          last = unavailable(what, "auth_service answered " + status.value(), e);
        } else {
          log.error(
              "auth_service answered {} for {} | body={}",
              status.value(),
              what,
              abbreviated(e.getResponseBodyAsString()));
          throw unavailable(what, "auth_service answered " + status.value(), e);
        }
      } catch (ResourceAccessException e) {
        last = unavailable(what, "auth_service could not be reached", e);
      } catch (RestClientException e) {
        // an answer that cannot be read will not read better the second time
        throw unavailable(what, "auth_service sent an answer that could not be read", e);
      }
      if (attempt < MAX_ATTEMPTS && pause) pause();
    }
    throw last;
  }

  private AuthUnavailableException unavailable(String what, String why, Exception cause) {
    log.warn("auth_service is not usable for {} | reason={} | {}", what, why, cause.getMessage());
    return new AuthUnavailableException("auth_service is not available.", cause);
  }

  private void pause() {
    if (retryBackoff.isZero() || retryBackoff.isNegative()) return;
    try {
      Thread.sleep(retryBackoff.toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AuthUnavailableException("The call to auth_service was interrupted.", e);
    }
  }

  private static boolean saysUserNotFound(RestClientResponseException e) {
    return e.getResponseBodyAsString().contains("USER_NOT_FOUND");
  }

  private static List<UserSnapshot> storable(List<UserSnapshot> users) {
    List<UserSnapshot> usable = new ArrayList<>(users.size());
    for (UserSnapshot user : users) {
      if (user != null && user.isStorable()) {
        usable.add(user);
      } else {
        log.warn("Skipping a user record from auth_service that cannot be stored");
      }
    }
    return usable;
  }

  /** An error body from another service is untrusted text: never log all of it. */
  private static String abbreviated(String body) {
    if (body == null || body.length() <= MAX_LOGGED_BODY) return body;
    return body.substring(0, MAX_LOGGED_BODY) + "...";
  }

  private record LookupResponse(List<UserSnapshot> users, List<Long> remaining) {}

  private record PageResponse(List<UserSnapshot> users, Long nextAfterId) {}
}
