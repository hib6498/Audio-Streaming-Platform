package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.PlaylistService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TrackServiceFailureTest {

    @Mock TrackRepository trackRepository;
    @Mock StorageService storageService;
    @Mock UserService userService;
    @Mock S3StorageService s3StorageService;
    @Mock PlaylistService playlistService;
    TrackService service;

    @BeforeEach
    void setUp() {
        service =
                new TrackService(
                        trackRepository, storageService, userService, s3StorageService, playlistService);
    }

    @Test
    void encoding_track_becomes_failed() {
        TrackEntity track = new TrackEntity().setTrackId(10L).setTrackStatus(TrackStatus.ENCODING);
        when(trackRepository.findById(10L)).thenReturn(Optional.of(track));
        when(trackRepository.save(track)).thenReturn(track);

        TrackEntity result = service.markTrackFailed(10L, "boom");

        assertThat(result.getTrackStatus()).isEqualTo(TrackStatus.FAILED);
        assertThat(result.getFailureReason()).isEqualTo("boom");
    }

    @Test
    void an_overlong_reason_is_truncated_to_fit_the_column() {
        TrackEntity track = new TrackEntity().setTrackId(10L).setTrackStatus(TrackStatus.ENCODING);
        when(trackRepository.findById(10L)).thenReturn(Optional.of(track));
        when(trackRepository.save(track)).thenReturn(track);

        service.markTrackFailed(10L, "x".repeat(5000));

        assertThat(track.getFailureReason()).hasSize(TrackService.MAX_FAILURE_REASON_LENGTH);
    }

    @Test
    void a_late_failed_message_does_not_downgrade_a_ready_track() {
        TrackEntity track = new TrackEntity().setTrackId(10L).setTrackStatus(TrackStatus.READY);
        when(trackRepository.findById(10L)).thenReturn(Optional.of(track));

        service.markTrackFailed(10L, "boom");

        assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.READY);
        assertThat(track.getFailureReason()).isNull();
        verify(trackRepository, never()).save(any());
    }

    @Test
    void unknown_track_raises_not_found() {
        when(trackRepository.findById(10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markTrackFailed(10L, "boom"))
                .isInstanceOf(NotFoundException.class);
    }
}