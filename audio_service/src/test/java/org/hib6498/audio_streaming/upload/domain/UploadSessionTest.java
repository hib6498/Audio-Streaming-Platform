package org.hib6498.audio_streaming.upload.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;
import org.junit.jupiter.api.Test;

/** The rules of an upload, with the clock and the storage passed in. */
class UploadSessionTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

  private static UploadSession pending(Instant expiresAt) {
    return UploadSession.start(10L, "uploads/10/source", "audio/mpeg", 1000L, expiresAt);
  }

  @Test
  void a_new_session_is_pending_until_it_expires() {
    UploadSession session = pending(NOW.plusSeconds(600));

    assertThat(session.status()).isEqualTo(UploadStatus.PENDING);
    assertThat(session.state(NOW)).isEqualTo(UploadState.PENDING);
    assertThat(session.state(NOW.plusSeconds(599))).isEqualTo(UploadState.PENDING);
  }

  @Test
  void a_session_is_expired_exactly_when_its_time_is_up_and_the_status_is_never_changed_by_that() {
    UploadSession session = pending(NOW);

    assertThat(session.state(NOW)).isEqualTo(UploadState.EXPIRED);
    assertThat(session.state(NOW.minusSeconds(1))).isEqualTo(UploadState.PENDING);
    assertThat(session.status()).isEqualTo(UploadStatus.PENDING);
  }

  @Test
  void completing_needs_a_file_of_exactly_the_declared_size() {
    UploadSession session = pending(NOW.plusSeconds(600));

    boolean changed = session.complete(NOW, () -> OptionalLong.of(1000L));

    assertThat(changed).isTrue();
    assertThat(session.status()).isEqualTo(UploadStatus.COMPLETED);
    assertThat(session.state(NOW)).isEqualTo(UploadState.COMPLETED);
  }

  @Test
  void a_missing_or_wrong_sized_file_refuses_and_changes_nothing() {
    UploadSession missing = pending(NOW.plusSeconds(600));
    UploadSession wrong = pending(NOW.plusSeconds(600));

    assertThatThrownBy(() -> missing.complete(NOW, OptionalLong::empty))
        .isInstanceOf(UploadObjectMissingException.class);
    assertThatThrownBy(() -> wrong.complete(NOW, () -> OptionalLong.of(999L)))
        .isInstanceOf(UploadObjectMissingException.class);

    assertThat(missing.status()).isEqualTo(UploadStatus.PENDING);
    assertThat(wrong.status()).isEqualTo(UploadStatus.PENDING);
  }

  @Test
  void an_expired_session_refuses_without_asking_storage() {
    UploadSession session = pending(NOW.minusSeconds(1));
    AtomicInteger asked = new AtomicInteger();

    assertThatThrownBy(
            () ->
                session.complete(
                    NOW,
                    () -> {
                      asked.incrementAndGet();
                      return OptionalLong.of(1000L);
                    }))
        .isInstanceOf(UploadExpiredException.class);

    assertThat(asked.get()).isZero();
    assertThat(session.status()).isEqualTo(UploadStatus.PENDING);
  }

  @Test
  void completing_again_is_harmless_even_after_the_time_is_up_and_asks_nobody() {
    UploadSession session = pending(NOW.plusSeconds(600));
    session.complete(NOW, () -> OptionalLong.of(1000L));
    AtomicInteger asked = new AtomicInteger();

    boolean changed =
        session.complete(
            NOW.plusSeconds(10_000),
            () -> {
              asked.incrementAndGet();
              return OptionalLong.empty();
            });

    assertThat(changed).isFalse();
    assertThat(asked.get()).isZero();
    assertThat(session.state(NOW.plusSeconds(10_000))).isEqualTo(UploadState.COMPLETED);
  }

  // ---------------------------------------------------------------- what may be uploaded

  @Test
  void the_policy_reports_every_problem_together_and_accepts_the_limit_itself() {
    UploadPolicy policy = new UploadPolicy(1_000_000L, java.util.List.of("audio/mpeg", "audio/ogg"));

    assertThat(policy.issuesWith("audio/mpeg", 1_000_000L)).isEmpty();
    assertThat(policy.issuesWith("video/mp4", 5_000_000L))
        .extracting(Issue::field)
        .containsExactlyInAnyOrder("contentType", "sizeBytes");
    assertThat(policy.issuesWith("audio/mpeg", 1_000_001L))
        .extracting(Issue::field)
        .containsExactly("sizeBytes");
    assertThatThrownBy(() -> policy.require("video/mp4", 1L))
        .isInstanceOf(InvalidInputException.class);
    policy.require("audio/ogg", 1L);
  }
}
