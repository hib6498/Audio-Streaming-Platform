package org.hib6498.audio_streaming.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.track.TrackLifecycle;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class UploadReconciliationTest {
  private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");
  private static final long SESSION = 5L;
  private static final long TRACK = 10L;
  private static final ObjectInfo SOME_FILE = new ObjectInfo(1000, "audio/mpeg");

  @Mock StorageStatusRepository sessions;
  @Mock TrackLifecycle tracks;
  @Mock ObjectStorage storage;
  @Mock TranscodeJobPublisher jobs;
  @Mock EncodingMetrics metrics;

  final NoTransactions tx = new NoTransactions();
  UploadReconciliation reconciliation;

  @BeforeEach
  void setUp() {
    reconciliation =
        new UploadReconciliation(
            sessions,
            tracks,
            storage,
            jobs,
            Clock.fixed(NOW, ZoneOffset.UTC),
            tx.template(),
            metrics,
            30,
            3,
            24,
            50);
  }

  private StorageStatusEntity completed(int redispatches) {
    return new StorageStatusEntity()
        .setId(SESSION)
        .setTrackId(TRACK)
        .setS3Key("uploads/10/source")
        .setStatus(UploadStatus.COMPLETED)
        .setCompletedAt(Timestamp.from(NOW.minus(Duration.ofHours(1))))
        .setRedispatches(redispatches);
  }

  /** The upload is overdue (queued an hour ago, no answer) and the track is still ENCODING. */
  private StorageStatusEntity overdue(int redispatches) {
    StorageStatusEntity session = completed(redispatches);
    when(sessions.findUnansweredCompletedBefore(
            eq(UploadStatus.COMPLETED),
            eq(Timestamp.from(NOW.minus(Duration.ofMinutes(30)))),
            any(Pageable.class)))
        .thenReturn(List.of(SESSION));
    when(sessions.findById(SESSION)).thenReturn(Optional.of(session));
    when(tracks.statusOf(TRACK)).thenReturn(TrackStatus.ENCODING);
    return session;
  }

  // ---------------------------------------------------------------- encodings that never answered

  @Test
  void a_result_in_storage_whose_answer_was_lost_makes_the_track_ready() {
    StorageStatusEntity session = overdue(0);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    assertThat(reconciliation.sweepStuckEncodings()).isEqualTo(1);

    verify(tracks).markReady(TRACK, "tracks/10/audio.ogg");
    assertThat(session.getSettledAt().toInstant()).isEqualTo(NOW);
    verify(jobs, never()).publish(any());
  }

  @Test
  void with_only_the_source_left_the_job_is_sent_again_and_the_clock_starts_over() {
    StorageStatusEntity session = overdue(1);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.empty());
    when(storage.stat(StorageKeys.uploadObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByIdForUpdate(SESSION)).thenReturn(Optional.of(session));

    assertThat(reconciliation.sweepStuckEncodings()).isEqualTo(1);

    verify(jobs)
        .publish(TrackProcessEvent.of(TRACK, "uploads/10/source", "tracks/10/audio.ogg"));
    assertThat(session.getRedispatches()).isEqualTo(2);
    assertThat(session.getCompletedAt().toInstant()).isEqualTo(NOW);
    assertThat(session.getSettledAt()).isNull();
    verify(tracks, never()).markFailed(any(), any());
  }

  @Test
  void after_the_last_allowed_attempt_the_track_is_failed_instead() {
    StorageStatusEntity session = overdue(3);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.empty());
    when(storage.stat(StorageKeys.uploadObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    assertThat(reconciliation.sweepStuckEncodings()).isEqualTo(1);

    verify(tracks).markFailed(TRACK, UploadReconciliation.LOST_FILE_REASON);
    verify(jobs, never()).publish(any());
    assertThat(session.getSettledAt()).isNotNull();
  }

  @Test
  void with_neither_result_nor_source_the_track_is_failed() {
    StorageStatusEntity session = overdue(0);
    when(storage.stat(any())).thenReturn(Optional.empty());
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    assertThat(reconciliation.sweepStuckEncodings()).isEqualTo(1);

    verify(tracks).markFailed(TRACK, UploadReconciliation.LOST_FILE_REASON);
    verify(jobs, never()).publish(any());
  }

  @Test
  void a_track_that_is_no_longer_encoding_is_only_settled() {
    StorageStatusEntity session = overdue(0);
    when(tracks.statusOf(TRACK)).thenReturn(TrackStatus.READY);
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    assertThat(reconciliation.sweepStuckEncodings()).isZero();

    assertThat(session.getSettledAt()).isNotNull();
    verifyNoInteractions(storage, jobs);
    verify(tracks, never()).markReady(any(), any());
    verify(tracks, never()).markFailed(any(), any());
  }

  @Test
  void a_track_that_was_deleted_is_settled_and_nothing_else_happens() {
    StorageStatusEntity session = overdue(0);
    when(tracks.statusOf(TRACK)).thenThrow(new NotFoundException(ErrorCode.TRACK_NOT_FOUND, "gone"));
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    assertThat(reconciliation.sweepStuckEncodings()).isZero();

    verifyNoInteractions(storage, jobs);
  }

  @Test
  void an_upload_answered_in_the_meantime_is_left_alone() {
    when(sessions.findUnansweredCompletedBefore(any(), any(), any(Pageable.class)))
        .thenReturn(List.of(SESSION));
    when(sessions.findById(SESSION))
        .thenReturn(Optional.of(completed(0).setSettledAt(Timestamp.from(NOW))));

    assertThat(reconciliation.sweepStuckEncodings()).isZero();

    verifyNoInteractions(storage, jobs);
    verify(tracks, never()).statusOf(any());
  }

  @Test
  void another_instance_that_sent_it_first_means_it_is_not_sent_twice() {
    overdue(1);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.empty());
    when(storage.stat(StorageKeys.uploadObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    // by the time this instance locks the row, the other one has counted a send
    when(sessions.findByIdForUpdate(SESSION)).thenReturn(Optional.of(completed(2)));

    assertThat(reconciliation.sweepStuckEncodings()).isZero();

    verify(jobs, never()).publish(any());
  }

  @Test
  void one_upload_that_cannot_be_handled_does_not_stop_the_others() {
    when(sessions.findUnansweredCompletedBefore(any(), any(), any(Pageable.class)))
        .thenReturn(List.of(7L, SESSION));
    when(sessions.findById(7L))
        .thenReturn(Optional.of(completed(0).setId(7L).setTrackId(70L)));
    when(tracks.statusOf(70L)).thenThrow(new IllegalStateException("database hiccup"));
    StorageStatusEntity second = completed(0);
    when(sessions.findById(SESSION)).thenReturn(Optional.of(second));
    when(tracks.statusOf(TRACK)).thenReturn(TrackStatus.ENCODING);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(second));

    assertThat(reconciliation.sweepStuckEncodings()).isEqualTo(1);

    verify(tracks).markReady(TRACK, "tracks/10/audio.ogg");
  }

  @Test
  void storage_is_asked_with_no_transaction_open() {
    overdue(0);
    when(storage.stat(any()))
        .thenAnswer(
            call -> {
              assertThat(tx.isOpen()).as("a transaction is open while asking storage").isFalse();
              return Optional.empty();
            });
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(completed(0)));

    reconciliation.sweepStuckEncodings();
  }

  @Test
  void what_is_sent_again_carries_an_id_of_its_own_that_is_forgotten_afterwards() {
    StorageStatusEntity session = overdue(0);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.empty());
    when(storage.stat(StorageKeys.uploadObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByIdForUpdate(SESSION)).thenReturn(Optional.of(session));
    doAnswer(
            call -> {
              assertThat(MDC.get("correlationId")).startsWith("sweep-");
              return null;
            })
        .when(jobs)
        .publish(any());

    reconciliation.sweepStuckEncodings();

    verify(jobs).publish(any());
    assertThat(MDC.get("correlationId")).isNull();
  }

  // ---------------------------------------------------------------- settling

  @Test
  void settling_records_the_time_once() {
    StorageStatusEntity session = completed(0);
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    reconciliation.settle(TRACK);
    Timestamp first = session.getSettledAt();
    assertThat(first.toInstant()).isEqualTo(NOW);

    session.setSettledAt(Timestamp.from(NOW.minusSeconds(60)));
    reconciliation.settle(TRACK);
    assertThat(session.getSettledAt().toInstant()).isEqualTo(NOW.minusSeconds(60));
  }

  @Test
  void settling_happens_inside_a_transaction_of_its_own_when_there_is_none() {
    StorageStatusEntity session = completed(0);
    when(sessions.findByTrackId(TRACK))
        .thenAnswer(
            call -> {
              assertThat(tx.isOpen()).isTrue();
              return Optional.of(session);
            });

    reconciliation.settle(TRACK);

    assertThat(tx.started()).isEqualTo(1);
  }

  @Test
  void this_class_never_relies_on_the_transactional_annotation() {
    // It calls its own methods, and a call from inside an object skips Spring's proxy: an
    // annotation would be ignored there, which is exactly the bug the transaction template avoids.
    for (java.lang.reflect.Method method : UploadReconciliation.class.getDeclaredMethods()) {
      assertThat(
              method.isAnnotationPresent(
                  org.springframework.transaction.annotation.Transactional.class))
          .as("%s must use the transaction template", method.getName())
          .isFalse();
    }
    assertThat(
            UploadReconciliation.class.isAnnotationPresent(
                org.springframework.transaction.annotation.Transactional.class))
        .isFalse();
  }

  @Test
  void settling_a_track_without_an_upload_is_fine() {
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.empty());

    reconciliation.settle(TRACK);
  }

  // ---------------------------------------------------------------- abandoned uploads

  private StorageStatusEntity abandoned() {
    StorageStatusEntity session =
        new StorageStatusEntity()
            .setId(SESSION)
            .setTrackId(TRACK)
            .setStatus(UploadStatus.PENDING)
            .setExpiresAt(Timestamp.from(NOW.minus(Duration.ofHours(48))));
    when(sessions.findPendingExpiredBefore(
            eq(UploadStatus.PENDING),
            eq(Timestamp.from(NOW.minus(Duration.ofHours(24)))),
            any(Pageable.class)))
        .thenReturn(List.of(SESSION));
    when(sessions.findByIdForUpdate(SESSION)).thenReturn(Optional.of(session));
    return session;
  }

  @Test
  void a_draft_nobody_finished_is_removed() {
    abandoned();
    when(tracks.discardDraft(TRACK)).thenReturn(true);

    assertThat(reconciliation.discardAbandonedUploads()).isEqualTo(1);

    verify(tracks).discardDraft(TRACK);
    verify(sessions, never()).deleteByTrackId(any());
  }

  @Test
  void a_leftover_session_without_a_draft_is_removed_by_itself() {
    abandoned();
    when(tracks.discardDraft(TRACK)).thenReturn(false);

    assertThat(reconciliation.discardAbandonedUploads()).isEqualTo(1);

    verify(sessions).deleteByTrackId(TRACK);
  }

  @Test
  void an_upload_completed_since_the_list_was_made_is_not_touched() {
    abandoned().setStatus(UploadStatus.COMPLETED);

    assertThat(reconciliation.discardAbandonedUploads()).isZero();

    verifyNoInteractions(tracks);
  }

  @Test
  void an_upload_whose_window_is_not_old_enough_is_not_touched() {
    abandoned().setExpiresAt(Timestamp.from(NOW.minus(Duration.ofHours(1))));

    assertThat(reconciliation.discardAbandonedUploads()).isZero();

    verifyNoInteractions(tracks);
  }

  // ---------------------------------------------------------------- metrics (D-091)

  @Test
  void an_answer_that_was_lost_is_counted_and_its_time_recorded() {
    StorageStatusEntity session = overdue(0);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    reconciliation.sweepStuckEncodings();

    verify(metrics).encoded(Duration.ofHours(1), EncodingMetrics.RECOVERED);
    verify(metrics).reconciled(EncodingMetrics.RECOVERED);
  }

  @Test
  void a_job_sent_again_is_counted() {
    overdue(0);
    when(storage.stat(StorageKeys.streamObject(TRACK))).thenReturn(Optional.empty());
    when(storage.stat(StorageKeys.uploadObject(TRACK))).thenReturn(Optional.of(SOME_FILE));
    when(sessions.findByIdForUpdate(SESSION)).thenReturn(Optional.of(completed(0)));

    reconciliation.sweepStuckEncodings();

    verify(metrics).reconciled(EncodingMetrics.RESENT);
  }

  @Test
  void settling_with_an_outcome_records_how_long_the_encoding_took() {
    StorageStatusEntity session = completed(0);
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    reconciliation.settle(TRACK, EncodingMetrics.SUCCEEDED);

    verify(metrics).encoded(Duration.ofHours(1), EncodingMetrics.SUCCEEDED);
  }

  @Test
  void settling_twice_records_only_the_first_time() {
    StorageStatusEntity session = completed(0);
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(session));

    reconciliation.settle(TRACK, EncodingMetrics.SUCCEEDED);
    reconciliation.settle(TRACK, EncodingMetrics.SUCCEEDED);

    verify(metrics, org.mockito.Mockito.times(1)).encoded(any(), any());
  }

  @Test
  void settling_without_an_outcome_records_nothing() {
    when(sessions.findByTrackId(TRACK)).thenReturn(Optional.of(completed(0)));

    reconciliation.settle(TRACK);

    verifyNoInteractions(metrics);
  }
}
