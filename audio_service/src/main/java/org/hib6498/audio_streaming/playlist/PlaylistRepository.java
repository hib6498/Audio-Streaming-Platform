package org.hib6498.audio_streaming.playlist;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Private to the playlist module. */
public interface PlaylistRepository extends JpaRepository<PlaylistEntity, Long> {
  Page<PlaylistEntity> findByOwnerId(Long ownerId, Pageable pageable);
}
