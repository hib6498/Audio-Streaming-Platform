package org.hib6498.audio_streaming.track;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.cache.ResponseCache;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.hib6498.audio_streaming.user.UserService;
import org.hib6498.audio_streaming.utils.NoTransactions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

/**
 * What deleting a track removes, and in which order. Who may delete is in the authorization test.
 */
@ExtendWith(MockitoExtension.class)
class TrackServiceDeleteTest {

  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 1L;
  private static final StorageKey UPLOAD = StorageKey.tracks("uploads/10/source");
  private static final StorageKey STREAM = StorageKey.tracks("tracks/10/audio.ogg");
  private static final StorageKey ARTWORK = StorageKey.assets("artwork/tracks/10/c1.png");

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

  @AfterEach
  void clearSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void
      the_owner_deletes_the_track_tells_the_other_modules_and_removes_both_audio_objects_and_the_artwork() {
    TrackEntity track = trackWithArtwork(ARTWORK.path());
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(events).publishEvent(new TrackDeleted(TRACK_ID));
    verify(trackRepository).delete(track);
    verify(objectStorage).delete(UPLOAD);
    verify(objectStorage).delete(STREAM);
    verify(objectStorage).delete(ARTWORK);
  }

  @Test
  void a_track_without_artwork_touches_no_artwork_file() {
    TrackEntity track = trackWithArtwork(null);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(objectStorage).delete(UPLOAD);
    verify(objectStorage).delete(STREAM);
    verifyNoMoreInteractions(objectStorage);
  }

  @Test
  void the_rows_go_before_the_files() {
    TrackEntity track = trackWithArtwork(ARTWORK.path());
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    service.deleteTrack(TRACK_ID, OWNER_ID);

    InOrder order = inOrder(events, trackRepository, objectStorage);
    order.verify(events).publishEvent(new TrackDeleted(TRACK_ID));
    order.verify(trackRepository).delete(track);
    order.verify(objectStorage, times(3)).delete(any());
  }

  @Test
  void the_files_are_only_removed_once_the_transaction_has_committed() {
    TrackEntity track = trackWithArtwork(ARTWORK.path());
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    TransactionSynchronizationManager.initSynchronization();

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(trackRepository).delete(track);
    verifyNoInteractions(objectStorage);

    TransactionSynchronizationUtils.triggerAfterCommit();

    verify(objectStorage).delete(UPLOAD);
    verify(objectStorage).delete(STREAM);
    verify(objectStorage).delete(ARTWORK);
  }

  @Test
  void a_rolled_back_delete_leaves_the_files_alone() {
    TrackEntity track = trackWithArtwork(ARTWORK.path());
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    TransactionSynchronizationManager.initSynchronization();

    service.deleteTrack(TRACK_ID, OWNER_ID);
    TransactionSynchronizationUtils.triggerAfterCompletion(
        org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);

    verifyNoInteractions(objectStorage);
  }

  @Test
  void a_storage_failure_does_not_fail_the_request_or_stop_the_other_deletions() {
    TrackEntity track = trackWithArtwork(ARTWORK.path());
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    doThrow(new RuntimeException("storage down")).when(objectStorage).delete(UPLOAD);
    doThrow(new StorageException("disk")).when(objectStorage).delete(ARTWORK);

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(trackRepository).delete(track);
    verify(objectStorage).delete(UPLOAD);
    verify(objectStorage).delete(STREAM);
    verify(objectStorage).delete(ARTWORK);
  }

  private static TrackEntity trackWithArtwork(String artwork) {
    TrackEntity track =
        new TrackEntity()
            .setTrackId(TRACK_ID)
            .setTitle("t")
            .setTrackStatus(TrackStatus.ENCODING)
            .setCoverArtKey(artwork);
    TrackUserEntity ownerRow = TrackUserEntity.of(track, OWNER_ID, TrackRole.OWNER);
    track.setFeatures(new ArrayList<>(List.of(ownerRow)));
    return track;
  }
}
