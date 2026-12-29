package org.hib6498.audio_streaming.playlist;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Private to the playlist module. */
public interface PlaylistRepository extends JpaRepository<PlaylistEntity, Long> {
  Page<PlaylistEntity> findByOwnerId(Long ownerId, Pageable pageable);

  @Query(
      "SELECT p.playlistId FROM PlaylistEntity p WHERE p.playlistId > :after ORDER BY p.playlistId")
  List<Long> findIdsAfter(@Param("after") long after, Limit limit);
}
