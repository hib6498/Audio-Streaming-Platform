package org.hib6498.audio_streaming.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserInfoRepository extends JpaRepository<UserInfoEntity, Long> {

  /** Users who are the owner or a featured artist on at least one READY track. */
  @Query(
      value =
          """
          SELECT u FROM UserInfoEntity u
          WHERE EXISTS (
              SELECT 1 FROM TrackUserEntity f
              WHERE f.userInfo = u
                AND f.track.trackStatus = org.hib6498.audio_streaming.track.TrackStatus.READY)
          """,
      countQuery =
          """
          SELECT COUNT(u) FROM UserInfoEntity u
          WHERE EXISTS (
              SELECT 1 FROM TrackUserEntity f
              WHERE f.userInfo = u
                AND f.track.trackStatus = org.hib6498.audio_streaming.track.TrackStatus.READY)
          """)
  Page<UserInfoEntity> findArtistsOfReadyTracks(Pageable pageable);
}
