package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.util.Optional;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class TrackServiceNotFoundCodesTest {

  @Mock TrackRepository trackRepository;
  @Mock ObjectStorage objectStorage;
  @Mock UserService userService;
  @Mock TrackQueryService trackQueryService;
  final NoTransactions tx = new NoTransactions();
  @Mock ApplicationEventPublisher events;
  TrackService service;

  @BeforeEach
  void setUp() {
    service =
        new TrackService(
            trackRepository, objectStorage, userService, events, trackQueryService, tx.template(),
            mock(ResponseCache.class));
    // lenient: each test uses only some of these lookups
    lenient().when(trackRepository.findById(99L)).thenReturn(Optional.empty());
    lenient().when(trackRepository.findByIdWithFeatures(99L)).thenReturn(Optional.empty());
  }

  @Test
  void reading_a_missing_track() {
    // the lifecycle calls are covered in TrackLifecycleTest
    assertThat(codeOf(() -> service.requireOwned(99L, 1L))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
  }

  @Test
  void changing_a_missing_track() {
    PatchTrackRequest patch = new PatchTrackRequest();
    patch.setTitle("x");

    assertThat(codeOf(() -> service.updateTrack(99L, 1L, patch)))
        .isEqualTo(ErrorCode.TRACK_NOT_FOUND);
    assertThat(codeOf(() -> service.deleteTrack(99L, 1L))).isEqualTo(ErrorCode.TRACK_NOT_FOUND);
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
