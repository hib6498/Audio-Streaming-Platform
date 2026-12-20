package org.hib6498.audio_streaming.upload;

import jakarta.persistence.LockModeType;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.hib6498.audio_streaming.upload.domain.UploadStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Private to the upload module. */
public interface StorageStatusRepository extends JpaRepository<StorageStatusEntity, Long> {

  /** Two concurrent completions queue up on this row, so only one of them sees PENDING. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM StorageStatusEntity s WHERE s.id = :id")
  Optional<StorageStatusEntity> findByIdForUpdate(@Param("id") Long id);

  /** Used when a track is deleted: its upload session goes with it. */
  @Modifying
  @Query("DELETE FROM StorageStatusEntity s WHERE s.trackId = :trackId")
  int deleteByTrackId(@Param("trackId") Long trackId);

  Optional<StorageStatusEntity> findByTrackId(Long trackId);

  /** Uploads whose job was queued before {@code before} and that have not been answered yet. */
  @Query(
      "SELECT s.id FROM StorageStatusEntity s WHERE s.status = :status AND s.settledAt IS NULL"
          + " AND s.completedAt < :before ORDER BY s.id")
  List<Long> findUnansweredCompletedBefore(
      @Param("status") UploadStatus status, @Param("before") Timestamp before, Pageable page);

  /** Uploads still waiting for a file whose time ran out before {@code before}. */
  @Query(
      "SELECT s.id FROM StorageStatusEntity s WHERE s.status = :status AND s.expiresAt < :before"
          + " ORDER BY s.id")
  List<Long> findPendingExpiredBefore(
      @Param("status") UploadStatus status, @Param("before") Timestamp before, Pageable page);

  /** For the metrics: uploads in this status whose answer has not been taken in. */
  @Query(
      "SELECT count(s) FROM StorageStatusEntity s WHERE s.status = :status AND s.settledAt IS NULL")
  long countUnsettled(@Param("status") UploadStatus status);

  /** For the metrics: when the oldest of those was completed, or null if there is none. */
  @Query(
      "SELECT min(s.completedAt) FROM StorageStatusEntity s WHERE s.status = :status AND s.settledAt IS NULL")
  Timestamp oldestUnsettledCompletedAt(@Param("status") UploadStatus status);
}
