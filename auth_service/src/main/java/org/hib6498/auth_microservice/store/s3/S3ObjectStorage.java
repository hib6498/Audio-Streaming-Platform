package org.hib6498.auth_microservice.store.s3;

import java.io.InputStream;
import java.util.Optional;
import org.hib6498.auth_microservice.exceptions.StorageException;
import org.hib6498.auth_microservice.store.ObjectStorage;
import org.hib6498.auth_microservice.store.StorageKey;
import org.hib6498.auth_microservice.store.StoredObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** The one class that knows the object store is S3 (Garage in development). */
@Component
public class S3ObjectStorage implements ObjectStorage {
  private final S3Client s3;
  private final String bucket;

  public S3ObjectStorage(S3Client s3, @Value("${s3.assets-bucket}") String bucket) {
    this.s3 = s3;
    this.bucket = bucket;
  }

  @Override
  public void put(StorageKey key, InputStream content, long sizeBytes, String contentType) {
    try {
      s3.putObject(
          PutObjectRequest.builder()
              .bucket(bucket)
              .key(key.path())
              .contentType(contentType)
              .contentLength(sizeBytes)
              .build(),
          RequestBody.fromInputStream(content, sizeBytes));
    } catch (SdkException e) {
      throw failed("store", key, e);
    }
  }

  @Override
  public Optional<StoredObject> get(StorageKey key) {
    try {
      ResponseInputStream<GetObjectResponse> stream =
          s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key.path()).build());
      GetObjectResponse response = stream.response();
      long size = response.contentLength() == null ? -1 : response.contentLength();
      return Optional.of(new StoredObject(stream, size, response.contentType()));
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    } catch (S3Exception e) {
      if (e.statusCode() == 404) return Optional.empty();
      throw failed("read", key, e);
    } catch (SdkException e) {
      throw failed("read", key, e);
    }
  }

  @Override
  public void delete(StorageKey key) {
    try {
      s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key.path()).build());
    } catch (SdkException e) {
      throw failed("delete", key, e);
    }
  }

  private static StorageException failed(String action, StorageKey key, SdkException cause) {
    return new StorageException("Object storage could not " + action + " " + key, cause);
  }
}
