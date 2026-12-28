package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.hib6498.audio_streaming.api.PageResponse;
import org.hib6498.audio_streaming.cache.Generation;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.TrackResponse;
import org.hib6498.audio_streaming.user.UserRef;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;

@TestPropertySource(properties = "cache.enabled=true")
@DirtiesContext
class ResponseCacheFlowTest extends AbstractIntegrationTest {
  @Autowired ResponseCache cache;
  @Autowired TransactionTemplate transactions;

  private final String key = UUID.randomUUID().toString();
  private final AtomicInteger loads = new AtomicInteger();

  @Test
  void a_stored_response_is_read_back_unchanged() {
    PageResponse<TrackResponse> first = load();
    PageResponse<TrackResponse> second = load();

    assertThat(second).isEqualTo(first);
    assertThat(loads).hasValue(1);
  }

  @Test
  void invalidating_a_group_makes_the_next_read_load_again() {
    load();

    cache.invalidate(Generation.TRACKS);
    load();

    assertThat(loads).hasValue(2);
  }

  @Test
  void invalidation_waits_for_the_commit() {
    load();

    transactions.executeWithoutResult(
        transaction -> {
          cache.invalidate(Generation.TRACKS);
          load();
          assertThat(loads).hasValue(1);
        });
    load();

    assertThat(loads).hasValue(2);
  }

  @Test
  void a_rolled_back_write_invalidates_nothing() {
    load();

    transactions.executeWithoutResult(
        transaction -> {
          cache.invalidate(Generation.TRACKS);
          transaction.setRollbackOnly();
        });
    load();

    assertThat(loads).hasValue(1);
  }

  @Test
  void a_failed_load_is_not_stored() {
    assertThatThrownBy(
            () ->
                get(
                    () -> {
                      throw new IllegalStateException("no such page");
                    }))
        .isInstanceOf(IllegalStateException.class);

    load();

    assertThat(loads).hasValue(1);
  }

  private PageResponse<TrackResponse> load() {
    return get(
        () -> {
          loads.incrementAndGet();
          UserRef owner = new UserRef(1L, "Ada", "/api/v1/users/1/avatar");
          TrackResponse track =
              new TrackResponse(
                  7L,
                  "Title",
                  TrackStatus.READY,
                  Instant.parse("2026-01-01T10:15:30.123456Z"),
                  owner,
                  List.of(owner),
                  "/api/v1/tracks/7/artwork",
                  null);
          return new PageResponse<>(List.of(track), 0, 20, 1, 1);
        });
  }

  private PageResponse<TrackResponse> get(
      java.util.function.Supplier<PageResponse<TrackResponse>> loader) {
    return cache.get(
        "test",
        key,
        Duration.ofMinutes(1),
        Set.of(Generation.TRACKS),
        new TypeReference<PageResponse<TrackResponse>>() {},
        loader);
  }
}
