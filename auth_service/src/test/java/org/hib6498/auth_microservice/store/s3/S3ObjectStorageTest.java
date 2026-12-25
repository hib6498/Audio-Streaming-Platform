package org.hib6498.auth_microservice.store.s3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import org.hib6498.auth_microservice.exceptions.StorageException;
import org.hib6498.auth_microservice.store.StorageKey;
import org.hib6498.auth_microservice.store.StoredObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@ExtendWith(MockitoExtension.class)
class S3ObjectStorageTest {
  private static final String BUCKET = "music-store-assets";

  @Mock S3Client s3;

  private S3ObjectStorage storage;

  @BeforeEach
  void setUp() {
    storage = new S3ObjectStorage(s3, BUCKET);
  }

  @Test
  void put_sends_the_declared_type_and_length_to_the_assets_bucket() {
    storage.put(
        new StorageKey("avatars/users/7/a.png"),
        new ByteArrayInputStream(new byte[] {1, 2, 3}),
        3,
        "image/png");

    ArgumentCaptor<PutObjectRequest> sent = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(s3).putObject(sent.capture(), any(RequestBody.class));
    assertThat(sent.getValue().bucket()).isEqualTo(BUCKET);
    assertThat(sent.getValue().key()).isEqualTo("avatars/users/7/a.png");
    assertThat(sent.getValue().contentType()).isEqualTo("image/png");
    assertThat(sent.getValue().contentLength()).isEqualTo(3L);
  }

  @Test
  void put_failure_becomes_a_storage_exception() {
    when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenThrow(SdkClientException.create("boom"));

    assertThatThrownBy(() ->
            storage.put(
                new StorageKey("a"), new ByteArrayInputStream(new byte[] {1}), 1, "image/png"))
        .isInstanceOf(StorageException.class)
        .hasCauseInstanceOf(SdkClientException.class);
  }

  @Test
  void get_returns_the_content_with_its_size_and_type() throws Exception {
    byte[] bytes = {5, 6, 7};
    GetObjectResponse response =
        GetObjectResponse.builder().contentLength(3L).contentType("image/png").build();
    when(s3.getObject(any(GetObjectRequest.class)))
        .thenReturn(
            new ResponseInputStream<>(
                response, AbortableInputStream.create(new ByteArrayInputStream(bytes))));

    try (StoredObject object = storage.get(new StorageKey("avatars/users/7/a.png")).orElseThrow()) {
      assertThat(object.content().readAllBytes()).isEqualTo(bytes);
      assertThat(object.sizeBytes()).isEqualTo(3);
      assertThat(object.contentType()).isEqualTo("image/png");
    }
    ArgumentCaptor<GetObjectRequest> sent = ArgumentCaptor.forClass(GetObjectRequest.class);
    verify(s3).getObject(sent.capture());
    assertThat(sent.getValue().bucket()).isEqualTo(BUCKET);
  }

  @Test
  void get_of_a_missing_object_is_empty_for_both_ways_s3_says_not_found() {
    when(s3.getObject(any(GetObjectRequest.class)))
        .thenThrow(NoSuchKeyException.builder().build())
        .thenThrow(S3Exception.builder().statusCode(404).build());

    assertThat(storage.get(new StorageKey("nope"))).isEmpty();
    assertThat(storage.get(new StorageKey("nope"))).isEmpty();
  }

  @Test
  void get_failure_becomes_a_storage_exception() {
    when(s3.getObject(any(GetObjectRequest.class)))
        .thenThrow(S3Exception.builder().statusCode(503).build());

    assertThatThrownBy(() -> storage.get(new StorageKey("a"))).isInstanceOf(StorageException.class);
  }

  @Test
  void delete_targets_the_assets_bucket() {
    storage.delete(new StorageKey("avatars/users/7/a.png"));

    ArgumentCaptor<DeleteObjectRequest> sent = ArgumentCaptor.forClass(DeleteObjectRequest.class);
    verify(s3).deleteObject(sent.capture());
    assertThat(sent.getValue().bucket()).isEqualTo(BUCKET);
    assertThat(sent.getValue().key()).isEqualTo("avatars/users/7/a.png");
  }

  @Test
  void delete_failure_becomes_a_storage_exception() {
    when(s3.deleteObject(any(DeleteObjectRequest.class)))
        .thenThrow(SdkClientException.create("boom"));

    assertThatThrownBy(() -> storage.delete(new StorageKey("a")))
        .isInstanceOf(StorageException.class);
  }
}
