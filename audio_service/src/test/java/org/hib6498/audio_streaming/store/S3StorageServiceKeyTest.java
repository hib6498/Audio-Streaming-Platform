package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URL;
import java.time.Instant;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.hib6498.audio_streaming.track.TrackStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.util.Pair;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/**
 * the upload key must not depend on the title. This test fails on the old code, which built the key
 * as trackId + "/" + title.
 *
 * <p>Do not assertThat(...) on a whole TrackEntity or StorageStatusEntity: their Lombok toString()
 * is circular. Compare strings only.
 */
@ExtendWith(MockitoExtension.class)
class S3StorageServiceKeyTest {

  private static final String HOSTILE_TITLE = "../my song? #1 & é/日本語.mp3";

  @Mock S3Client s3Client;
  @Mock S3Presigner presigner;
  @Mock StorageStatusRepository storageStatusRepository;
  @Mock PresignedPutObjectRequest presigned;

  @InjectMocks S3StorageService service;

  @BeforeEach
  void setUp() throws Exception {
    ReflectionTestUtils.setField(service, "trackBucket", "music-store");
    ReflectionTestUtils.setField(service, "assetsBucket", "music-store-assets");
    when(presigner.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(presigned);
    when(presigned.expiration()).thenReturn(Instant.now().plusSeconds(1200));
    when(presigned.url()).thenReturn(new URL("http://localhost:3900/signed"));
    when(storageStatusRepository.save(any(StorageStatusEntity.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void presigned_upload_key_ignores_the_title() {
    TrackEntity track = draftTrack(10L, HOSTILE_TITLE);

    Pair<StorageStatusEntity, URL> result =
        service.generatePresignedUrlForTrackUpload(track, "audio/mpeg", 1234L);

    ArgumentCaptor<PutObjectPresignRequest> captor =
        ArgumentCaptor.forClass(PutObjectPresignRequest.class);
    verify(presigner).presignPutObject(captor.capture());
    String signedKey = captor.getValue().putObjectRequest().key();
    String signedBucket = captor.getValue().putObjectRequest().bucket();

    assertThat(signedKey).isEqualTo("uploads/10/source");
    assertThat(signedBucket).isEqualTo("music-store");
    assertThat(result.getFirst().getS3Key()).isEqualTo(signedKey);
  }

  @Test
  void two_tracks_with_the_same_title_get_different_keys() {
    service.generatePresignedUrlForTrackUpload(draftTrack(10L, "Same title"), "audio/mpeg", 1234L);
    service.generatePresignedUrlForTrackUpload(draftTrack(11L, "Same title"), "audio/mpeg", 1234L);

    ArgumentCaptor<PutObjectPresignRequest> captor =
        ArgumentCaptor.forClass(PutObjectPresignRequest.class);
    verify(presigner, org.mockito.Mockito.times(2)).presignPutObject(captor.capture());

    assertThat(captor.getAllValues().get(0).putObjectRequest().key())
        .isEqualTo("uploads/10/source");
    assertThat(captor.getAllValues().get(1).putObjectRequest().key())
        .isEqualTo("uploads/11/source");
  }

  @Test
  void the_signed_request_and_the_stored_row_carry_the_declared_type_and_size() {
    TrackEntity track = draftTrack(10L, "t");

    service.generatePresignedUrlForTrackUpload(track, "audio/flac", 5_000_000L);

    ArgumentCaptor<PutObjectPresignRequest> signed =
        ArgumentCaptor.forClass(PutObjectPresignRequest.class);
    verify(presigner).presignPutObject(signed.capture());
    assertThat(signed.getValue().putObjectRequest().contentType()).isEqualTo("audio/flac");
    assertThat(signed.getValue().putObjectRequest().contentLength()).isEqualTo(5_000_000L);

    ArgumentCaptor<StorageStatusEntity> saved = ArgumentCaptor.forClass(StorageStatusEntity.class);
    verify(storageStatusRepository).save(saved.capture());
    assertThat(saved.getValue().getContentType()).isEqualTo("audio/flac");
    assertThat(saved.getValue().getSizeBytes()).isEqualTo(5_000_000L);
    assertThat(saved.getValue().getStatus()).isEqualTo(UploadStatus.PENDING);
  }

  private static TrackEntity draftTrack(long id, String title) {
    return new TrackEntity().setTrackId(id).setTitle(title).setTrackStatus(TrackStatus.DRAFT);
  }
}
