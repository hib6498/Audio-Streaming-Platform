package org.hib6498.audio_streaming.playlist;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlaylistRepository extends JpaRepository<PlaylistEntity, Long> {
  // The owner is fetched with the page, instead of with one extra query per playlist.
  @Override
  @EntityGraph(attributePaths = "userInfo")
  Page<PlaylistEntity> findAll(Pageable pageable);

  @EntityGraph(attributePaths = "userInfo")
  Page<PlaylistEntity> findByUserInfo_UserId(Long userId, Pageable pageable);
}
