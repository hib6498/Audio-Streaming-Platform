package org.hib6498.audio_streaming.upload;

import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import jakarta.persistence.*;
import java.sql.Timestamp;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * One upload session of a track: where the client was told to put the file, what it declared, and
 * whether it said it was done. It belongs to the upload module and refers to the track by id; the
 * catalog does not know it exists.
 */
@Entity
@Table(name = "storage_status")
@Data
@Accessors(chain = true)
@EqualsAndHashCode(of = "id")
public class StorageStatusEntity {

  @Id
  @SequenceGenerator(
      name = "storage_status_seq",
      sequenceName = "storage_status_id_seq",
      allocationSize = 50)
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "storage_status_seq")
  private Long id;

  @Column(name = "s3_key", nullable = false)
  private String s3Key;

  @Column(name = "track_id", nullable = false, updatable = false)
  private Long trackId;

  @Column(name = "expires_at", nullable = false, updatable = false)
  private Timestamp expiresAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private UploadStatus status;

  @Column(name = "content_type", nullable = false, length = 100)
  private String contentType;

  @Column(name = "size_bytes", nullable = false)
  private Long sizeBytes;

  /** When the client said it was done (the transcode job was queued then). */
  @Column(name = "completed_at")
  private Timestamp completedAt;

  /** When the transcode answer was taken in. Empty while the track is still being encoded. */
  @Column(name = "settled_at")
  private Timestamp settledAt;

  /** How many times the job was sent again because no answer came. */
  @Column(name = "redispatches", nullable = false)
  private int redispatches;
}
