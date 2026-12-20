package org.hib6498.audio_streaming.store.s3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.SignedUrl;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StoredObject;
import org.hib6498.audio_streaming.store.UploadTicket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * The S3 client is a mock, but the presigner is real: it signs offline, so the URLs these tests
 * look at are the ones the adapter would really hand out.
 */
@ExtendWith(MockitoExtension.class)
class S3ObjectStorageTest {
  private static final String TRACKS = "music-store";
  private static final String ASSETS = "music-store-assets";

  @Mock S3Client s3;

  private S3Presigner presigner;
  private S3ObjectStorage storage;

  @BeforeEach
  void setUp() {
    presigner =
        S3Presigner.builder()
            .region(Region.of("garage"))
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("key", "secret")))
            .endpointOverride(URI.create("http://localhost:3900"))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
    storage = new S3ObjectStorage(s3, presigner, TRACKS, ASSETS);
  }

  @AfterEach
  void tearDown() {
    presigner.close();
  }

  // ---- tickets and links

  @Test
  void upload_ticket_points_at_the_tracks_bucket_and_signs_type_and_size() {
    UploadTicket ticket =
        storage.createUploadTicket(
            StorageKey.tracks("uploads/42/source"), "audio/mpeg", 8421337, Duration.ofMinutes(20));

    String url = ticket.url().toString();
    assertThat(url).startsWith("http://localhost:3900/music-store/uploads/42/source?");
    assertThat(url).contains("X-Amz-Signature=");
    String query = URLDecoder.decode(ticket.url().getQuery(), StandardCharsets.UTF_8);
    assertThat(query).contains("content-type").contains("content-length");
    assertThat(ticket.headers()).containsExactly(java.util.Map.entry("Content-Type", "audio/mpeg"));
    assertThat(ticket.expiresAt())
        .isBetween(
            Instant.now().plus(Duration.ofMinutes(19)), Instant.now().plus(Duration.ofMinutes(21)));
  }

  @Test
  void the_area_decides_the_bucket() {
    UploadTicket ticket =
        storage.createUploadTicket(
            StorageKey.assets("artwork/tracks/1/a.png"), "image/png", 10, Duration.ofMinutes(5));

    assertThat(ticket.url().toString())
        .startsWith("http://localhost:3900/music-store-assets/artwork/tracks/1/a.png?");
  }

  @Test
  void download_url_points_at_the_key_and_expires_when_asked() {
    SignedUrl signed =
        storage.createDownloadUrl(StorageKey.tracks("tracks/42/audio.ogg"), Duration.ofMinutes(20));

    assertThat(signed.url().toString())
        .startsWith("http://localhost:3900/music-store/tracks/42/audio.ogg?")
        .contains("X-Amz-Signature=");
    assertThat(signed.expiresAt())
        .isBetween(
            Instant.now().plus(Duration.ofMinutes(19)), Instant.now().plus(Duration.ofMinutes(21)));
  }

  // ---- stat

  @Test
  void stat_reports_size_and_type() {
    when(s3.headObject(any(HeadObjectRequest.class)))
        .thenReturn(
            HeadObjectResponse.builder().contentLength(7L).contentType("audio/ogg").build());

    assertThat(storage.stat(StorageKey.tracks("tracks/1/audio.ogg")))
        .contains(new ObjectInfo(7, "audio/ogg"));

    ArgumentCaptor<HeadObjectRequest> sent = ArgumentCaptor.forClass(HeadObjectRequest.class);
    verify(s3).headObject(sent.capture());
    assertThat(sent.getValue().bucket()).isEqualTo(TRACKS);
    assertThat(sent.getValue().key()).isEqualTo("tracks/1/audio.ogg");
  }

  @Test
  void stat_of_a_missing_object_is_empty_for_both_ways_s3_says_not_found() {
    when(s3.headObject(any(HeadObjectRequest.class)))
        .thenThrow(NoSuchKeyException.builder().build())
        .thenThrow(S3Exception.builder().statusCode(404).build());

    assertThat(storage.stat(StorageKey.tracks("a"))).isEmpty();
    assertThat(storage.stat(StorageKey.tracks("a"))).isEmpty();
  }

  @Test
  void stat_failures_other_than_not_found_become_storage_exceptions() {
    when(s3.headObject(any(HeadObjectRequest.class)))
        .thenThrow(S3Exception.builder().statusCode(500).build())
        .thenThrow(SdkClientException.create("connection refused"));

    assertThatThrownBy(() -> storage.stat(StorageKey.tracks("a")))
        .isInstanceOf(StorageException.class)
        .hasCauseInstanceOf(S3Exception.class);
    assertThatThrownBy(() -> storage.stat(StorageKey.tracks("a")))
        .isInstanceOf(StorageException.class)
        .hasCauseInstanceOf(SdkClientException.class);
  }

  // ---- put

  @Test
  void put_sends_the_declared_type_and_length_to_the_right_bucket() {
    byte[] bytes = {1, 2, 3};

    storage.put(
        StorageKey.assets("artwork/a.png"), new ByteArrayInputStream(bytes), 3, "image/png");

    ArgumentCaptor<PutObjectRequest> sent = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(s3).putObject(sent.capture(), any(RequestBody.class));
    assertThat(sent.getValue().bucket()).isEqualTo(ASSETS);
    assertThat(sent.getValue().key()).isEqualTo("artwork/a.png");
    assertThat(sent.getValue().contentType()).isEqualTo("image/png");
    assertThat(sent.getValue().contentLength()).isEqualTo(3L);
  }

  @Test
  void put_failure_becomes_a_storage_exception() {
    when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenThrow(SdkClientException.create("boom"));

    assertThatThrownBy(() ->
            storage.put(
                StorageKey.assets("a"), new ByteArrayInputStream(new byte[] {1}), 1, "image/png"))
        .isInstanceOf(StorageException.class)
        .hasCauseInstanceOf(SdkClientException.class);
  }

  // ---- get

  @Test
  void get_returns_the_content_with_its_size_and_type() throws Exception {
    byte[] bytes = {5, 6, 7};
    GetObjectResponse response =
        GetObjectResponse.builder().contentLength(3L).contentType("image/png").build();
    when(s3.getObject(any(GetObjectRequest.class)))
        .thenReturn(
            new ResponseInputStream<>(
                response, AbortableInputStream.create(new ByteArrayInputStream(bytes))));

    try (StoredObject object = storage.get(StorageKey.assets("artwork/a.png")).orElseThrow()) {
      assertThat(object.content().readAllBytes()).isEqualTo(bytes);
      assertThat(object.sizeBytes()).isEqualTo(3);
      assertThat(object.contentType()).isEqualTo("image/png");
    }
    ArgumentCaptor<GetObjectRequest> sent = ArgumentCaptor.forClass(GetObjectRequest.class);
    verify(s3).getObject(sent.capture());
    assertThat(sent.getValue().bucket()).isEqualTo(ASSETS);
  }

  @Test
  void get_of_a_missing_object_is_empty() {
    when(s3.getObject(any(GetObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());

    assertThat(storage.get(StorageKey.assets("nope"))).isEmpty();
  }

  @Test
  void get_failure_becomes_a_storage_exception() {
    when(s3.getObject(any(GetObjectRequest.class)))
        .thenThrow(S3Exception.builder().statusCode(503).build());

    assertThatThrownBy(() -> storage.get(StorageKey.assets("a")))
        .isInstanceOf(StorageException.class);
  }

  // ---- delete

  @Test
  void delete_targets_the_bucket_of_the_area() {
    storage.delete(StorageKey.tracks("uploads/9/source"));

    ArgumentCaptor<DeleteObjectRequest> sent = ArgumentCaptor.forClass(DeleteObjectRequest.class);
    verify(s3).deleteObject(sent.capture());
    assertThat(sent.getValue().bucket()).isEqualTo(TRACKS);
    assertThat(sent.getValue().key()).isEqualTo("uploads/9/source");
  }

  @Test
  void delete_failure_becomes_a_storage_exception() {
    when(s3.deleteObject(any(DeleteObjectRequest.class)))
        .thenThrow(SdkClientException.create("boom"));

    assertThatThrownBy(() -> storage.delete(StorageKey.tracks("a")))
        .isInstanceOf(StorageException.class);
  }
}
