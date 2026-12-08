package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/** The calls the upload module makes on the catalog: draft, encoding, ready. */
@ExtendWith(MockitoExtension.class)
class TrackServiceLifecycleTest {

  @Mock TrackRepository trackRepository;
  @Mock TrackUserService trackUserService;
  @Mock ObjectStorage objectStorage;
  @Mock UserService userService;
  @Mock ApplicationEventPublisher events;

  TrackService service;

  @BeforeEach
  void setUp() {
    service =
        new TrackService(trackRepository, trackUserService, objectStorage, userService, events);
  }

  @Test
  void a_draft_is_saved_and_its_owner_recorded_and_the_new_id_returned() {
    when(trackRepository.save(any()))
        .thenAnswer(
            call -> {
              TrackEntity saved = call.getArgument(0);
              return saved.setTrackId(42L);
            });

    Long trackId = service.createDraft("Night Drive", 7L);

    assertThat(trackId).isEqualTo(42L);
    ArgumentCaptor<TrackEntity> saved = ArgumentCaptor.forClass(TrackEntity.class);
    verify(trackRepository).save(saved.capture());
    assertThat(saved.getValue().getTitle()).isEqualTo("Night Drive");
    assertThat(saved.getValue().getTrackStatus()).isEqualTo(TrackStatus.DRAFT);
    verify(trackUserService).saveFeaturesForTrack(saved.getValue(), List.of(7L), 7L);
  }

  @Test
  void a_draft_moves_to_encoding() {
    TrackEntity track = new TrackEntity().setTrackId(10L).setTrackStatus(TrackStatus.DRAFT);
    when(trackRepository.findById(10L)).thenReturn(Optional.of(track));

    service.markEncoding(10L);

    assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void only_a_draft_may_move_to_encoding() {
    for (TrackStatus status :
        List.of(TrackStatus.ENCODING, TrackStatus.READY, TrackStatus.FAILED)) {
      TrackEntity track = new TrackEntity().setTrackId(10L).setTrackStatus(status);
      when(trackRepository.findById(10L)).thenReturn(Optional.of(track));

      assertThatThrownBy(() -> service.markEncoding(10L))
          .isInstanceOf(IllegalStateException.class);
      assertThat(track.getTrackStatus()).isEqualTo(status);
    }
  }

  @Test
  void a_finished_transcode_makes_the_track_ready_with_its_stream_key_and_no_failure_reason() {
    TrackEntity track =
        new TrackEntity()
            .setTrackId(10L)
            .setTrackStatus(TrackStatus.ENCODING)
            .setFailureReason("left over");
    when(trackRepository.findById(10L)).thenReturn(Optional.of(track));
    when(trackRepository.save(track)).thenReturn(track);

    TrackEntity result = service.markCompleteTrackUpload(10L, "tracks/10/audio.ogg");

    assertThat(result.getTrackStatus()).isEqualTo(TrackStatus.READY);
    assertThat(result.getStreamKey()).isEqualTo("tracks/10/audio.ogg");
    assertThat(result.getFailureReason()).isNull();
  }

  @Test
  void the_status_of_a_track_is_read_without_handing_out_the_entity() {
    when(trackRepository.findById(10L))
        .thenReturn(
            Optional.of(new TrackEntity().setTrackId(10L).setTrackStatus(TrackStatus.ENCODING)));

    assertThat(service.statusOf(10L)).isEqualTo(TrackStatus.ENCODING);
  }

  @Test
  void ownership_is_answered_by_the_track_user_service() {
    when(trackUserService.isOwner(10L, 7L)).thenReturn(true);
    when(trackUserService.isOwner(10L, 8L)).thenReturn(false);

    assertThat(service.isOwner(10L, 7L)).isTrue();
    assertThat(service.isOwner(10L, 8L)).isFalse();
  }
}
