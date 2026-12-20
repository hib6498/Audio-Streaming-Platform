package org.hib6498.audio_streaming.store.s3;

import java.io.InputStream;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.hib6498.audio_streaming.store.ObjectInfo;
import org.hib6498.audio_streaming.store.ObjectStorage;
import org.hib6498.audio_streaming.store.SignedUrl;
import org.hib6498.audio_streaming.store.StorageException;
import org.hib6498.audio_streaming.store.StorageKey;
import org.hib6498.audio_streaming.store.StorageKey.Area;
import org.hib6498.audio_streaming.store.StoredObject;
import org.hib6498.audio_streaming.store.UploadTicket;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/** The one class that knows the object store is S3 (Garage in development). */
@Component
public class S3ObjectStorage implements ObjectStorage {
  private final S3Client s3;
  private final S3Presigner presigner;
  private final Map<Area, String> buckets = new EnumMap<>(Area.class);

  public S3ObjectStorage(
      S3Client s3,
      S3Presigner presigner,
      @Value("${s3.track-bucket}") String trackBucket,
      @Value("${s3.assets-bucket}") String assetsBucket) {
    this.s3 = s3;
    this.presigner = presigner;
    buckets.put(Area.TRACKS, trackBucket);
    buckets.put(Area.ASSETS, assetsBucket);
  }

  @Override
  public UploadTicket createUploadTicket(
      StorageKey key, String contentType, long sizeBytes, Duration validFor) {
    try {
      // Signing the type and length makes the store itself refuse a different file.
      PutObjectRequest request =
          PutObjectRequest.builder()
              .bucket(bucketOf(key))
              .key(key.path())
              .contentType(contentType)
              .contentLength(sizeBytes)
              .build();
      PresignedPutObjectRequest signed =
          presigner.presignPutObject(
              PutObjectPresignRequest.builder()
                  .putObjectRequest(request)
                  .signatureDuration(validFor)
                  .build());
      return new UploadTicket(
          signed.url(), Map.of("Content-Type", contentType), signed.expiration());
    } catch (SdkException e) {
      throw failed("sign an upload for", key, e);
    }
  }

  @Override
  public SignedUrl createDownloadUrl(StorageKey key, Duration validFor) {
    try {
      PresignedGetObjectRequest signed =
          presigner.presignGetObject(
              GetObjectPresignRequest.builder()
                  .getObjectRequest(
                      GetObjectRequest.builder().bucket(bucketOf(key)).key(key.path()).build())
                  .signatureDuration(validFor)
                  .build());
      return new SignedUrl(signed.url(), signed.expiration());
    } catch (SdkException e) {
      throw failed("sign a download of", key, e);
    }
  }

  @Override
  public Optional<ObjectInfo> stat(StorageKey key) {
    try {
      HeadObjectResponse head =
          s3.headObject(HeadObjectRequest.builder().bucket(bucketOf(key)).key(key.path()).build());
      long size = head.contentLength() == null ? 0 : head.contentLength();
      return Optional.of(new ObjectInfo(size, head.contentType()));
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    } catch (S3Exception e) {
      if (e.statusCode() == 404) return Optional.empty();
      throw failed("look at", key, e);
    } catch (SdkException e) {
      throw failed("look at", key, e);
    }
  }

  @Override
  public void put(StorageKey key, InputStream content, long sizeBytes, String contentType) {
    try {
      s3.putObject(
          PutObjectRequest.builder()
              .bucket(bucketOf(key))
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
          s3.getObject(GetObjectRequest.builder().bucket(bucketOf(key)).key(key.path()).build());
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
      s3.deleteObject(DeleteObjectRequest.builder().bucket(bucketOf(key)).key(key.path()).build());
    } catch (SdkException e) {
      throw failed("delete", key, e);
    }
  }

  private String bucketOf(StorageKey key) {
    return buckets.get(key.area());
  }

  private static StorageException failed(String action, StorageKey key, SdkException cause) {
    return new StorageException("Object storage could not " + action + " " + key, cause);
  }
}
