package org.hib6498.audio_streaming.store;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StorageStatusRepository extends JpaRepository<StorageStatusEntity, Long> {
  Optional<StorageStatusEntity> findByTrackAndStatus(TrackEntity track, UploadStatus status);

  Optional<StorageStatusEntity> findByTrack_TrackId(Long trackId);

  /** Two concurrent completions queue up on this row, so only one of them sees PENDING. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM StorageStatusEntity s WHERE s.id = :id")
  Optional<StorageStatusEntity> findByIdForUpdate(@Param("id") Long id);
}
