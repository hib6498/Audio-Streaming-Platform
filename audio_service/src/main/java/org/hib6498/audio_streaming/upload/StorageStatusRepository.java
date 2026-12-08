package org.hib6498.audio_streaming.upload;

import jakarta.persistence.LockModeType;
import java.util.Optional;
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
}
