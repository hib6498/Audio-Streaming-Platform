package org.hib6498.audio_streaming.track;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackUserRepository extends JpaRepository<TrackUserEntity, TrackUserKey> {
  @Query(
      """
      SELECT f FROM TrackUserEntity f JOIN FETCH f.userInfo
      WHERE f.track.trackId IN :trackIds
      """)
  List<TrackUserEntity> findByTrackIds(@Param("trackIds") Collection<Long> trackIds);

  boolean existsByTrack_TrackIdAndUserInfo_UserIdAndRole(Long trackId, Long userId, TrackRole role);
}
