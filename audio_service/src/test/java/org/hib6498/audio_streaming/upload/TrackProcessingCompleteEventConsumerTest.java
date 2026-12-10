package org.hib6498.audio_streaming.upload;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.track.TrackService;
import org.hib6498.audio_streaming.track.domain.IllegalTrackTransitionException;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.upload.events.TrackProcessingCompleteEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

@ExtendWith(MockitoExtension.class)
class TrackProcessingCompleteEventConsumerTest {

  @Mock TrackService trackService;
  TrackProcessingCompleteEventConsumer consumer;

  @BeforeEach
  void setUp() {
    consumer = new TrackProcessingCompleteEventConsumer(trackService);
  }

  @Test
  void success_marks_track_ready() {
    consumer.onTranscodeResult(
        new TrackProcessingCompleteEvent(10L, "tracks/10/audio.ogg", "SUCCESS", null, null));

    verify(trackService).markCompleteTrackUpload(10L, "tracks/10/audio.ogg");
    verify(trackService, never()).markTrackFailed(any(), any());
  }

  @Test
  void failure_marks_track_failed_and_never_ready() {
    consumer.onTranscodeResult(new TrackProcessingCompleteEvent(10L, null, "FAILED", "bad codec", null));

    verify(trackService).markTrackFailed(10L, "bad codec");
    verify(trackService, never()).markCompleteTrackUpload(any(), any());
  }

  @Test
  void unknown_status_is_rejected_without_requeue() {
    var message = new TrackProcessingCompleteEvent(10L, "k", "WHATEVER", null, null);

    assertThatThrownBy(() -> consumer.onTranscodeResult(message))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    verifyNoInteractions(trackService);
  }

  @Test
  void success_without_s3Key_is_rejected_without_requeue() {
    var message = new TrackProcessingCompleteEvent(10L, null, "SUCCESS", null, null);

    assertThatThrownBy(() -> consumer.onTranscodeResult(message))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    verifyNoInteractions(trackService);
  }

  @Test
  void message_without_trackId_is_rejected_without_requeue() {
    var message = new TrackProcessingCompleteEvent(null, "k", "SUCCESS", null, null);

    assertThatThrownBy(() -> consumer.onTranscodeResult(message))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    verifyNoInteractions(trackService);
  }

  @Test
  void result_for_a_deleted_track_is_swallowed_so_it_is_not_redelivered_forever() {
    doThrow(new NotFoundException("gone")).when(trackService).markTrackFailed(10L, "x");

    assertThatCode(() ->
            consumer.onTranscodeResult(new TrackProcessingCompleteEvent(10L, null, "FAILED", "x", null)))
        .doesNotThrowAnyException();
  }

  @Test
  void a_result_the_track_can_never_accept_is_rejected_without_requeue() {
    doThrow(new IllegalTrackTransitionException(10L, TrackStatus.DRAFT, "become ready"))
        .when(trackService)
        .markCompleteTrackUpload(10L, "tracks/10/audio.ogg");

    var message = new TrackProcessingCompleteEvent(10L, "tracks/10/audio.ogg", "SUCCESS", null, null);

    assertThatThrownBy(() -> consumer.onTranscodeResult(message))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
  }

  @Test
  void a_result_without_a_version_is_version_one() {
    consumer.onTranscodeResult(
        new TrackProcessingCompleteEvent(10L, "tracks/10/audio.ogg", "SUCCESS", null, null));

    verify(trackService).markCompleteTrackUpload(10L, "tracks/10/audio.ogg");
  }

  @Test
  void a_result_from_a_newer_schema_is_rejected_not_guessed_at() {
    var message = new TrackProcessingCompleteEvent(10L, "tracks/10/audio.ogg", "SUCCESS", null, 2);

    assertThatThrownBy(() -> consumer.onTranscodeResult(message))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    verifyNoInteractions(trackService);
  }
}
