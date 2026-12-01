package org.hib6498.audio_streaming.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.hib6498.audio_streaming.store.StorageStatusEntity;
import org.hib6498.audio_streaming.store.StorageService;
import org.hib6498.audio_streaming.store.S3StorageService;
import org.hib6498.audio_streaming.store.UploadStatus;
import org.hib6498.audio_streaming.track.dtos.TrackProcessEvent;
import org.hib6498.audio_streaming.track.dtos.TrackUploadCompleteRequest;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.hib6498.audio_streaming.user.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Phase 1 / Step 6: the transcode job tells the worker both keys, so the worker never invents one.
 * Strings are compared, never whole entities (circular toString).
 */
@ExtendWith(MockitoExtension.class)
class TrackControllerUploadKeysTest {

    @Mock TrackService trackService;
    @Mock StorageService storageService;
    @Mock UserService userService;
    @Mock TrackUserService trackUserService;
    @Mock S3StorageService s3StorageService;
    @Mock TrackEventProducer trackEventProducer;

    @InjectMocks TrackController controller;

    @Test
    void completing_an_upload_sends_the_source_key_and_the_output_key() {
        UserInfoEntity caller = new UserInfoEntity().setUserId(1L);
        when(userService.populateUserInfoObject(caller)).thenReturn(caller);
        StorageStatusEntity status =
                new StorageStatusEntity()
                        .setId(100L)
                        .setS3Key("uploads/10/source")
                        .setStatus(UploadStatus.COMPLETED);
        when(s3StorageService.presignedPutRequestComplete(100L)).thenReturn(status);
        TrackEntity track = new TrackEntity().setTrackId(10L).setTitle("t");
        when(trackService.markTrackEncoding(10L, 100L, 1L)).thenReturn(track);

        controller.completeTrackUpload(new TrackUploadCompleteRequest(10L, 100L), caller);

        ArgumentCaptor<TrackProcessEvent> captor = ArgumentCaptor.forClass(TrackProcessEvent.class);
        verify(trackEventProducer).sendTrackProcessEvent(captor.capture());
        TrackProcessEvent event = captor.getValue();
        assertThat(event.trackId()).isEqualTo(10L);
        assertThat(event.s3Key()).isEqualTo("uploads/10/source");
        assertThat(event.outputKey()).isEqualTo("tracks/10/audio.ogg");
    }
}
