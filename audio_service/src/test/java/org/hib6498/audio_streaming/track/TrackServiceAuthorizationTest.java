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
import java.util.Set;
import org.hib6498.audio_streaming.exceptions.ForbiddenException;
import org.hib6498.audio_streaming.playlist.PlaylistService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.store.StorageStatusEntity;
import org.hib6498.audio_streaming.store.UploadStatus;
import org.hib6498.audio_streaming.track.dtos.UpdateTrackMetadataRequest;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

/**
 * Phase 1 / Step 1: ownership rules.
 *
 * <p>Plain unit tests: no Spring context, no database. NOTE: do not assertThat(...) on a whole
 * TrackEntity or its features list. Their Lombok toString() is circular (track -> features ->
 * track) and would blow the stack when an assertion failure tries to print them.
 */
@ExtendWith(MockitoExtension.class)
class TrackServiceAuthorizationTest {

    private static final long TRACK_ID = 10L;
    private static final long UPLOAD_ID = 100L;
    private static final long OWNER_ID = 1L;
    private static final long OTHER_ID = 2L;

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

    // ---------------------------------------------------------------- updating metadata

    @Test
    void non_owner_cannot_take_over_a_track_by_sending_featureIds() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
        var request = new UpdateTrackMetadataRequest("hijacked", null, Optional.of(Set.of(OTHER_ID)));

        assertThatThrownBy(() -> service.saveTrackMetadata(user(OTHER_ID), request, TRACK_ID))
                .isInstanceOf(ForbiddenException.class);

        assertThat(track.getTitle()).isEqualTo("original");
        assertThat(ownerIdOf(track)).isEqualTo(OWNER_ID);
        verifyNoInteractions(userService); // features were never even looked up
    }

    @Test
    void non_owner_cannot_write_artwork_to_disk() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
        var request =
                new UpdateTrackMetadataRequest("x", mock(MultipartFile.class), Optional.empty());

        assertThatThrownBy(() -> service.saveTrackMetadata(user(OTHER_ID), request, TRACK_ID))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(storageService);
    }

    @Test
    void owner_can_rename_track() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
        var request = new UpdateTrackMetadataRequest("new title", null, Optional.empty());

        TrackEntity result = service.saveTrackMetadata(user(OWNER_ID), request, TRACK_ID);

        assertThat(result.getTitle()).isEqualTo("new title");
    }

    @Test
    void owner_can_set_features_and_stays_owner() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
        when(userService.gatherUsersInfo(List.of(3L))).thenReturn(List.of(user(3L)));
        var request = new UpdateTrackMetadataRequest("t", null, Optional.of(Set.of(3L)));

        service.saveTrackMetadata(user(OWNER_ID), request, TRACK_ID);

        assertThat(ownerIdOf(track)).isEqualTo(OWNER_ID);
        assertThat(track.getFeatures()).hasSize(2);
    }

    // ---------------------------------------------------------------- deleting (characterization)

    @Test
    void non_owner_cannot_delete_track() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

        assertThatThrownBy(() -> service.deleteTrack(TRACK_ID, user(OTHER_ID)))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(s3StorageService, playlistService);
        verify(trackRepository, never()).delete(any());
    }

    @Test
    void owner_can_delete_track() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

        service.deleteTrack(TRACK_ID, user(OWNER_ID));

        verify(s3StorageService).deleteObject(TRACK_ID + "/original");
        verify(playlistService).deleteTrackInstances(track);
        verify(trackRepository).delete(track);
    }

    // ---------------------------------------------------------------- completing an upload

    @Test
    void non_owner_cannot_complete_someone_elses_upload() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));

        assertThatThrownBy(() -> service.markTrackEncoding(TRACK_ID, UPLOAD_ID, OTHER_ID))
                .isInstanceOf(ForbiddenException.class);

        assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.DRAFT);
        verify(trackRepository, never()).save(any());
    }

    @Test
    void owner_cannot_attach_an_upload_that_belongs_to_another_track() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
        long someoneElsesUploadId = 999L;

        assertThatThrownBy(() -> service.markTrackEncoding(TRACK_ID, someoneElsesUploadId, OWNER_ID))
                .isInstanceOf(ForbiddenException.class);

        assertThat(track.getTrackStatus()).isEqualTo(TrackStatus.DRAFT);
        verify(trackRepository, never()).save(any());
    }

    @Test
    void owner_can_complete_own_upload() {
        TrackEntity track = trackOwnedBy(OWNER_ID, UPLOAD_ID);
        when(trackRepository.findByIdWithFeatures(TRACK_ID)).thenReturn(Optional.of(track));
        when(trackRepository.save(track)).thenReturn(track);

        TrackEntity result = service.markTrackEncoding(TRACK_ID, UPLOAD_ID, OWNER_ID);

        assertThat(result.getTrackStatus()).isEqualTo(TrackStatus.ENCODING);
    }

    // ---------------------------------------------------------------- helpers

    private static UserInfoEntity user(long id) {
        return new UserInfoEntity().setUserId(id).setUsername("user" + id).setDisplayName("User " + id);
    }

    private static TrackEntity trackOwnedBy(long ownerId, long uploadId) {
        TrackEntity track =
                new TrackEntity()
                        .setTrackId(TRACK_ID)
                        .setTitle("original")
                        .setTrackStatus(TrackStatus.DRAFT);
        track.setStore(
                new StorageStatusEntity()
                        .setId(uploadId)
                        .setS3Key(TRACK_ID + "/original")
                        .setStatus(UploadStatus.PENDING));
        TrackUserEntity ownerRow =
                new TrackUserEntity()
                        .setKey(new TrackUserKey().setTrackId(TRACK_ID).setUserId(ownerId))
                        .setTrack(track)
                        .setUserInfo(user(ownerId))
                        .setRole(TrackRole.OWNER);
        track.setFeatures(new ArrayList<>(List.of(ownerRow)));
        return track;
    }

    private static Long ownerIdOf(TrackEntity track) {
        return track.getFeatures().stream()
                .filter(f -> f.getRole() == TrackRole.OWNER)
                .findAny()
                .orElseThrow()
                .getUserInfo()
                .getUserId();
    }
}