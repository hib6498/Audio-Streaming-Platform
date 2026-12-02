package org.hib6498.audio_streaming.store;

import jakarta.persistence.*;
import java.sql.Timestamp;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;
import org.hib6498.audio_streaming.track.TrackEntity;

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

  @OneToOne(mappedBy = "store")
  private TrackEntity track;

  @Column(name = "expires_at", nullable = false, updatable = false)
  private Timestamp expiresAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private UploadStatus status;

  @Column(name = "content_type", nullable = false, length = 100)
  private String contentType;

  @Column(name = "size_bytes", nullable = false)
  private Long sizeBytes;
}
