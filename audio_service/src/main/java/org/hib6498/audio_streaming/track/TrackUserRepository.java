package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackUserRepository extends JpaRepository<TrackUserEntity, TrackUserKey> {
  @Query("SELECT f FROM TrackUserEntity f WHERE f.key.trackId IN :trackIds")
  List<TrackUserEntity> findByTrackIds(@Param("trackIds") Collection<Long> trackIds);

  boolean existsByKey_TrackIdAndKey_UserIdAndRole(Long trackId, Long userId, TrackRole role);
}
