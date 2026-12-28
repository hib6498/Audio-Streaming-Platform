package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKeys;
import org.hib6498.audio_streaming.track.domain.IllegalTrackTransitionException;
import org.hib6498.audio_streaming.track.domain.Track;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/** The calls the upload module makes on the catalog: draft, encoding, ready, failed. */
@ExtendWith(MockitoExtension.class)
class TrackLifecycleTest {

  @Mock TrackRepository trackRepository;
  @Mock TrackUserService trackUserService;
  @Mock ObjectStorage objectStorage;
  @Mock ApplicationEventPublisher events;

  TrackLifecycle lifecycle;

  @BeforeEach
  void setUp() {
    lifecycle = new TrackLifecycle(
            trackRepository, trackUserService, objectStorage, events, mock(ResponseCache.class));
  }

  private TrackEntity stored(long id, TrackStatus status) {
    TrackEntity track = TrackFixtures.owned(id, status);
    when(trackRepository.findByIdWithFeatures(id)).thenReturn(Optional.of(track));
    return track;
  }

  // ---------------------------------------------------------------- draft

  @Test
  void a_draft_is_saved_and_its_owner_recorded_and_the_new_id_returned() {
    when(trackRepository.save(any()))
        .thenAnswer(call -> ((TrackEntity) call.getArgument(0)).setTrackId(42L));

    Long trackId = lifecycle.createDraft("Night Drive", 7L);

    assertThat(trackId).isEqualTo(42L);
    ArgumentCaptor<TrackEntity> saved = ArgumentCaptor.forClass(TrackEntity.class);
    verify(trackRepository).save(saved.capture());
    assertThat(saved.getValue().getTitle()).isEqualTo("Night Drive");
    assertThat(saved.getValue().getTrackStatus()).isEqualTo(TrackStatus.DRAFT);
    verify(trackUserService).saveFeaturesForTrack(saved.getValue(), List.of(7L), 7L);
  }

  // ---------------------------------------------------------------- encoding

  @Test
  void a_draft_moves_to_encoding() {
    TrackEntity track = stored(10L, TrackStatus.DRAFT);

    lifecycle.markEncoding(10L);

    assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void only_a_draft_may_move_to_encoding() {
    for (TrackStatus status :
        List.of(TrackStatus.ENCODING, TrackStatus.READY, TrackStatus.FAILED)) {
      TrackEntity track = stored(10L, status);

      assertThatThrownBy(() -> lifecycle.markEncoding(10L))
          .isInstanceOf(IllegalTrackTransitionException.class);
      assertThat(track.getTrackStatus()).isEqualTo(status);
    }
  }

  // ---------------------------------------------------------------- ready

  @Test
  void a_finished_transcode_makes_the_track_ready_with_its_stream_key_and_no_failure_reason() {
    TrackEntity track = stored(10L, TrackStatus.ENCODING).setFailureReason("left over");
    when(trackRepository.save(track)).thenReturn(track);

    lifecycle.markReady(10L, "tracks/10/audio.ogg");

    assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.READY);
    assertThat(track.getStreamKey()).isEqualTo("tracks/10/audio.ogg");
    assertThat(track.getFailureReason()).isNull();
  }

  @Test
  void the_same_finished_result_arriving_twice_changes_nothing() {
    TrackEntity track = stored(10L, TrackStatus.READY).setStreamKey("tracks/10/audio.ogg");

    lifecycle.markReady(10L, "tracks/10/audio.ogg");

    assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.READY);
    verify(trackRepository, never()).save(any());
  }

  @Test
  void a_finished_result_for_a_track_that_cannot_accept_it_is_refused() {
    for (TrackStatus status : List.of(TrackStatus.DRAFT, TrackStatus.FAILED)) {
      TrackEntity track = stored(10L, status);

      assertThatThrownBy(() -> lifecycle.markReady(10L, "tracks/10/audio.ogg"))
          .isInstanceOf(IllegalTrackTransitionException.class);
      assertThat(track.getTrackStatus()).isEqualTo(status);
    }
  }

  // ---------------------------------------------------------------- failed

  @Test
  void an_encoding_track_becomes_failed() {
    TrackEntity track = stored(10L, TrackStatus.ENCODING);
    when(trackRepository.save(track)).thenReturn(track);

    lifecycle.markFailed(10L, "boom");

    assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.FAILED);
    assertThat(track.getFailureReason()).isEqualTo("boom");
  }

  @Test
  void an_overlong_reason_is_truncated_to_fit_the_column() {
    TrackEntity track = stored(10L, TrackStatus.ENCODING);
    when(trackRepository.save(track)).thenReturn(track);

    lifecycle.markFailed(10L, "x".repeat(5000));

    assertThat(track.getFailureReason()).hasSize(Track.MAX_FAILURE_REASON_LENGTH);
  }

  @Test
  void a_late_failed_message_does_not_downgrade_a_ready_track() {
    TrackEntity track = stored(10L, TrackStatus.READY);

    lifecycle.markFailed(10L, "boom");

    assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.READY);
    assertThat(track.getFailureReason()).isNull();
    verify(trackRepository, never()).save(any());
  }

  // ---------------------------------------------------------------- reading

  @Test
  void the_status_of_a_track_is_read_without_handing_out_the_entity() {
    stored(10L, TrackStatus.ENCODING);

    assertThat(lifecycle.statusOf(10L)).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void only_the_owner_is_the_owner() {
    stored(10L, TrackStatus.DRAFT);

    assertThat(lifecycle.isOwner(10L, TrackFixtures.OWNER_ID)).isTrue();
    assertThat(lifecycle.isOwner(10L, 99L)).isFalse();
  }

  @Test
  void a_missing_track_is_404_track_not_found_on_every_call() {
    when(trackRepository.findByIdWithFeatures(99L)).thenReturn(Optional.empty());

    for (Runnable call :
        List.<Runnable>of(
            () -> lifecycle.statusOf(99L),
            () -> lifecycle.markEncoding(99L),
            () -> lifecycle.markReady(99L, "tracks/99/audio.ogg"),
            () -> lifecycle.markFailed(99L, "boom"))) {
      assertThatThrownBy(call::run)
          .isInstanceOfSatisfying(
              NotFoundException.class,
              e -> assertThat(e.getCode()).isEqualTo(ErrorCode.TRACK_NOT_FOUND));
    }
    assertThat(lifecycle.isOwner(99L, 1L)).isFalse();
  }

  // ---------------------------------------------------------------- discarding a draft

  @Test
  void a_draft_is_removed_with_everything_that_belongs_to_it() {
    TrackEntity draft = stored(10L, TrackStatus.DRAFT).setCoverArtKey("artwork/tracks/10/a.png");

    assertThat(lifecycle.discardDraft(10L)).isTrue();

    verify(events).publishEvent(new TrackDeleted(10L));
    verify(trackRepository).delete(draft);
    // outside a transaction the files go at once
    verify(objectStorage).delete(StorageKeys.uploadObject(10L));
    verify(objectStorage).delete(StorageKeys.streamObject(10L));
    verify(objectStorage).delete(StorageKey.assets("artwork/tracks/10/a.png"));
  }

  @Test
  void a_track_that_is_past_draft_is_never_discarded() {
    for (TrackStatus status :
        List.of(TrackStatus.ENCODING, TrackStatus.READY, TrackStatus.FAILED)) {
      stored(10L, status);

      assertThat(lifecycle.discardDraft(10L)).isFalse();
    }

    verify(trackRepository, never()).delete(any());
    verify(events, never()).publishEvent(any(Object.class));
    verify(objectStorage, never()).delete(any());
  }

  @Test
  void discarding_a_track_that_is_gone_changes_nothing() {
    when(trackRepository.findByIdWithFeatures(99L)).thenReturn(Optional.empty());

    assertThat(lifecycle.discardDraft(99L)).isFalse();

    verify(trackRepository, never()).delete(any());
  }
}
