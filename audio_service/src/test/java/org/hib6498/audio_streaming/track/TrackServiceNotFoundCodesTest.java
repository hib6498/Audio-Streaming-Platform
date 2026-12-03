package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;

import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.playlist.PlaylistService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TrackServiceNotFoundCodesTest {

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
    // lenient: each test uses only some of these lookups
    lenient().when(trackRepository.findById(99L)).thenReturn(Optional.empty());
    lenient().when(trackRepository.findByIdWithStore(99L)).thenReturn(Optional.empty());
    lenient().when(trackRepository.findByIdWithFeatures(99L)).thenReturn(Optional.empty());
  }

  @Test
  void reading_a_missing_track() {
    assertThat(codeOf(() -> service.getTrack(99L))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.getTrackWithStore(99L))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
  }

  @Test
  void changing_a_missing_track() {
    PatchTrackRequest patch = new PatchTrackRequest();
    patch.setTitle("x");

    assertThat(codeOf(() -> service.requireOwned(99L, 1L))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.updateTrack(99L, 1L, patch)))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.deleteTrack(99L, 1L))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.markCompleteTrackUpload(99L, "tracks/99/audio.ogg")))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.markTrackFailed(99L, "boom")))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
  }

  private static ErrorCode codeOf(Runnable call) {
    try {
      call.run();
    } catch (NotFoundException e) {
      return e.getCode();
    }
    throw new AssertionError("expected a NotFoundException");
  }
}
