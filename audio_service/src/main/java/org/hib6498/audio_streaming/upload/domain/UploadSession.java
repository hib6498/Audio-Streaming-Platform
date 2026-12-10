package org.hib6498.audio_streaming.upload.domain;

import java.time.Instant;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * One upload of one track's audio file: where the client was told to put it, what it declared,
 * and whether it has said it is done. Plain Java; the clock and the storage are passed in.
 */
public final class UploadSession {
  private final Long id;
  private final Long trackId;
  private final String objectKey;
  private final String contentType;
  private final long sizeBytes;
  private final Instant expiresAt;
  private UploadStatus status;

  private UploadSession(
      Long id,
      Long trackId,
      String objectKey,
      String contentType,
      long sizeBytes,
      Instant expiresAt,
      UploadStatus status) {
    this.id = id;
    this.trackId = trackId;
    this.objectKey = objectKey;
    this.contentType = contentType;
    this.sizeBytes = sizeBytes;
    this.expiresAt = expiresAt;
    this.status = status;
  }

  /** A new session, waiting for the file. */
  public static UploadSession start(
      Long trackId, String objectKey, String contentType, long sizeBytes, Instant expiresAt) {
    return new UploadSession(
        null, trackId, objectKey, contentType, sizeBytes, expiresAt, UploadStatus.PENDING);
  }

  /** A session as it was stored. */
  public static UploadSession rehydrate(
      Long id,
      Long trackId,
      String objectKey,
      String contentType,
      long sizeBytes,
      Instant expiresAt,
      UploadStatus status) {
    return new UploadSession(id, trackId, objectKey, contentType, sizeBytes, expiresAt, status);
  }

  public Long id() {
    return id;
  }

  public Long trackId() {
    return trackId;
  }

  public String objectKey() {
    return objectKey;
  }

  public String contentType() {
    return contentType;
  }

  public long sizeBytes() {
    return sizeBytes;
  }

  public Instant expiresAt() {
    return expiresAt;
  }

  public UploadStatus status() {
    return status;
  }

  public boolean isCompleted() {
    return status == UploadStatus.COMPLETED;
  }

  /** EXPIRED is never stored: it follows from the clock, so no job has to flip it. */
  public UploadState state(Instant now) {
    if (status == UploadStatus.COMPLETED) return UploadState.COMPLETED;
    return expiresAt.isAfter(now) ? UploadState.PENDING : UploadState.EXPIRED;
  }

  /**
   * The client says it is done. Already completed: nothing changes and false is returned, so a
   * repeated call is harmless. Otherwise the session must not have expired, and storage must hold
   * a file of exactly the declared size; {@code storedSize} is only asked for once the first
   * condition holds, so an expired upload costs no storage call.
   */
  public boolean complete(Instant now, Supplier<OptionalLong> storedSize) {
    if (isCompleted()) return false;
    if (state(now) == UploadState.EXPIRED) throw new UploadExpiredException();
    OptionalLong stored = storedSize.get();
    if (stored.isEmpty() || stored.getAsLong() != sizeBytes) {
      throw new UploadObjectMissingException();
    }
    this.status = UploadStatus.COMPLETED;
    return true;
  }
}
