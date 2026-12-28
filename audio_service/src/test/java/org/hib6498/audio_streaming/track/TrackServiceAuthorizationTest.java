package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.track.domain.NotTrackOwnerException;
import org.hib6498.audio_streaming.track.domain.TrackNotVisibleException;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.track.dtos.PatchTrackRequest;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Who may change a track. Plain unit tests: no Spring context, no database. NOTE: do not
 * assertThat(...) on a whole TrackEntity or its features list. Their Lombok toString() is circular
 * (track -> features -> track) and would blow the stack when an assertion failure tries to print
 * them.
 */
@ExtendWith(MockitoExtension.class)
class TrackServiceAuthorizationTest {

  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 1L;
  private static final long OTHER_ID = 2L;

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
  }

  // ---------------------------------------------------------------- the ownership gate

  @Test
  void the_owner_gets_the_track_in_every_status() {
    for (TrackStatus status : TrackStatus.values()) {
      TrackEntity track = trackOwnedBy(OWNER_ID, status);
      when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

      assertThat(service.requireOwned(TRACK_ID, OWNER_ID).getTrackId()).isEqualTo(TRACK_ID);
    }
  }

  @Test
  void someone_else_gets_403_for_a_published_track() {
    TrackEntity track = trackOwnedBy(OWNER_ID, TrackStatus.READY);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThatThrownBy(() -> service.requireOwned(TRACK_ID, OTHER_ID))
        .isInstanceOf(NotTrackOwnerException.class);
  }

  @Test
  void someone_else_gets_404_for_a_track_that_is_not_published() {
    for (TrackStatus status :
        List.of(TrackStatus.DRAFT, TrackStatus.ENCODING, TrackStatus.FAILED)) {
      TrackEntity track = trackOwnedBy(OWNER_ID, status);
      when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

      assertThatThrownBy(() -> service.requireOwned(TRACK_ID, OTHER_ID))
          .isInstanceOf(TrackNotVisibleException.class);
    }
  }

  @Test
  void a_missing_track_is_404() {
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.requireOwned(TRACK_ID, OWNER_ID))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.getCode()).isEqualTo(ErrorCode.TRACK_NOT_FOUND));
  }

  @Test
  void a_track_without_an_owner_is_an_internal_error_not_a_403() {
    TrackEntity track = trackOwnedBy(OWNER_ID, TrackStatus.READY);
    track.getFeatures().clear();
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThatThrownBy(() -> service.requireOwned(TRACK_ID, OWNER_ID))
        .isInstanceOf(IllegalStateException.class);
  }

  // ---------------------------------------------------------------- the gate in front of changes

  @Test
  void a_non_owner_cannot_take_over_a_track_by_sending_featured_artists() {
    TrackEntity track = trackOwnedBy(OWNER_ID, TrackStatus.READY);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    PatchTrackRequest patch = new PatchTrackRequest();
    patch.setTitle("hijacked");
    patch.setFeaturedArtistIds(List.of(OTHER_ID));

    assertThatThrownBy(() -> service.updateTrack(TRACK_ID, OTHER_ID, patch))
        .isInstanceOf(NotTrackOwnerException.class);

    assertThat(track.getTitle()).isEqualTo("original");
    assertThat(ownerIdOf(track)).isEqualTo(OWNER_ID);
    verifyNoInteractions(userService);
  }

  @Test
  void a_non_owner_cannot_edit_a_track_that_is_not_published_and_does_not_learn_it_exists() {
    TrackEntity track = trackOwnedBy(OWNER_ID, TrackStatus.ENCODING);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    PatchTrackRequest patch = new PatchTrackRequest();
    patch.setTitle("x");

    assertThatThrownBy(() -> service.updateTrack(TRACK_ID, OTHER_ID, patch))
        .isInstanceOf(TrackNotVisibleException.class);

    assertThat(track.getTitle()).isEqualTo("original");
  }

  @Test
  void a_non_owner_cannot_delete_a_published_track() {
    TrackEntity track = trackOwnedBy(OWNER_ID, TrackStatus.READY);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThatThrownBy(() -> service.deleteTrack(TRACK_ID, OTHER_ID))
        .isInstanceOf(NotTrackOwnerException.class);

    verifyNoInteractions(objectStorage, events);
    verify(trackRepository, never()).delete(any());
  }

  @Test
  void a_non_owner_cannot_delete_a_track_that_is_not_published_and_does_not_learn_it_exists() {
    TrackEntity track = trackOwnedBy(OWNER_ID, TrackStatus.FAILED);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    assertThatThrownBy(() -> service.deleteTrack(TRACK_ID, OTHER_ID))
        .isInstanceOf(TrackNotVisibleException.class);

    verifyNoInteractions(objectStorage, events);
    verify(trackRepository, never()).delete(any());
  }

  // ---------------------------------------------------------------- helpers

  private static TrackEntity trackOwnedBy(long ownerId, TrackStatus status) {
    TrackEntity track =
        new TrackEntity().setTrackId(TRACK_ID).setTitle("original").setTrackStatus(status);
    TrackUserEntity ownerRow = TrackUserEntity.of(track, ownerId, TrackRole.OWNER);
    track.setFeatures(new ArrayList<>(List.of(ownerRow)));
    return track;
  }

  private static Long ownerIdOf(TrackEntity track) {
    return track.getFeatures().stream()
        .filter(f -> f.getRole() == TrackRole.OWNER)
        .findAny()
        .orElseThrow()
        .userId();
  }
}
