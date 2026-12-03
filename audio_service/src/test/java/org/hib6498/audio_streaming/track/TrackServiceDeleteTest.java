package org.hib6498.audio_streaming.track;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.playlist.PlaylistService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

/**
 * What deleting a track removes, and in which order. Who may delete is in the authorization test.
 */
@ExtendWith(MockitoExtension.class)
class TrackServiceDeleteTest {

  private static final long TRACK_ID = 10L;
  private static final long OWNER_ID = 1L;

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

  @AfterEach
  void clearSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void the_owner_deletes_the_track_its_playlist_entries_both_audio_objects_and_the_artwork() {
    TrackEntity track = trackWithArtwork("/art/cover.png");
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(playlistService).deleteTrackInstances(track);
    verify(trackRepository).delete(track);
    verify(s3StorageService).deleteObject("uploads/10/source");
    verify(s3StorageService).deleteObject("tracks/10/audio.ogg");
    verify(storageService).deleteArtwork("/art/cover.png");
  }

  @Test
  void a_track_without_artwork_touches_no_artwork_file() {
    TrackEntity track = trackWithArtwork(null);
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verifyNoInteractions(storageService);
  }

  @Test
  void the_rows_go_before_the_files() {
    TrackEntity track = trackWithArtwork("/art/cover.png");
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

    service.deleteTrack(TRACK_ID, OWNER_ID);

    InOrder order = inOrder(playlistService, trackRepository, s3StorageService, storageService);
    order.verify(playlistService).deleteTrackInstances(track);
    order.verify(trackRepository).delete(track);
    order.verify(s3StorageService, times(2)).deleteObject(any());
    order.verify(storageService).deleteArtwork(any());
  }

  @Test
  void the_files_are_only_removed_once_the_transaction_has_committed() {
    TrackEntity track = trackWithArtwork("/art/cover.png");
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    TransactionSynchronizationManager.initSynchronization();

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(trackRepository).delete(track);
    verifyNoInteractions(s3StorageService, storageService);

    TransactionSynchronizationUtils.triggerAfterCommit();

    verify(s3StorageService).deleteObject("uploads/10/source");
    verify(s3StorageService).deleteObject("tracks/10/audio.ogg");
    verify(storageService).deleteArtwork("/art/cover.png");
  }

  @Test
  void a_rolled_back_delete_leaves_the_files_alone() {
    TrackEntity track = trackWithArtwork("/art/cover.png");
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    TransactionSynchronizationManager.initSynchronization();

    service.deleteTrack(TRACK_ID, OWNER_ID);
    TransactionSynchronizationUtils.triggerAfterCompletion(
        org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);

    verifyNoInteractions(s3StorageService, storageService);
  }

  @Test
  void a_storage_failure_does_not_fail_the_request_or_stop_the_other_deletions() {
    TrackEntity track = trackWithArtwork("/art/cover.png");
    when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
    doThrow(new RuntimeException("storage down")).when(s3StorageService).deleteObject(any());
    doThrow(new StorageException("disk")).when(storageService).deleteArtwork(any());

    service.deleteTrack(TRACK_ID, OWNER_ID);

    verify(trackRepository).delete(track);
    verify(s3StorageService).deleteObject("uploads/10/source");
    verify(s3StorageService).deleteObject("tracks/10/audio.ogg");
    verify(storageService).deleteArtwork("/art/cover.png");
  }

  private static TrackEntity trackWithArtwork(String artwork) {
    TrackEntity track =
        new TrackEntity()
            .setTrackId(TRACK_ID)
            .setTitle("t")
            .setTrackStatus(TrackStatus.ENCODING)
            .setCoverArt(artwork);
    TrackUserEntity ownerRow =
        new TrackUserEntity()
            .setKey(new TrackUserKey().setTrackId(TRACK_ID).setUserId(OWNER_ID))
            .setTrack(track)
            .setUserInfo(new UserInfoEntity().setUserId(OWNER_ID).setDisplayName("Ada"))
            .setRole(TrackRole.OWNER);
    track.setFeatures(new ArrayList<>(List.of(ownerRow)));
    return track;
  }
}
