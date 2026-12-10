package org.hib6498.audio_streaming.upload;

import java.sql.Timestamp;
import org.hib6498.audio_streaming.upload.domain.UploadSession;

/** Translates between the stored upload row and the domain's {@link UploadSession}. */
final class UploadSessionMapper {
  private UploadSessionMapper() {}

  static UploadSession toDomain(StorageStatusEntity entity) {
    return UploadSession.rehydrate(
        entity.getId(),
        entity.getTrackId(),
        entity.getS3Key(),
        entity.getContentType(),
        entity.getSizeBytes(),
        entity.getExpiresAt().toInstant(),
        entity.getStatus());
  }

  /** A row for a session that has not been stored yet. */
  static StorageStatusEntity toNewEntity(UploadSession session) {
    return new StorageStatusEntity()
        .setStatus(session.status())
        .setTrackId(session.trackId())
        .setS3Key(session.objectKey())
        .setContentType(session.contentType())
        .setSizeBytes(session.sizeBytes())
        .setExpiresAt(Timestamp.from(session.expiresAt()));
  }

  /** Copies what a rule may have changed back onto the stored row. */
  static void writeBack(UploadSession session, StorageStatusEntity entity) {
    entity.setStatus(session.status());
  }
}
