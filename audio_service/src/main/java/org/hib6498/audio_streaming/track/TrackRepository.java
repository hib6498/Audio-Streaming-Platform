package org.hib6498.audio_streaming.track;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackRepository extends JpaRepository<TrackEntity, Long> {
  Page<TrackEntity> findByTrackStatus(TrackStatus status, Pageable pageable);

  @Query(
      value =
          """
          SELECT t FROM TrackEntity t JOIN t.features f
          WHERE f.userInfo.userId = :userId
            AND f.role = org.hib6498.audio_streaming.track.TrackRole.OWNER
          """,
      countQuery =
          """
          SELECT COUNT(t) FROM TrackEntity t JOIN t.features f
          WHERE f.userInfo.userId = :userId
            AND f.role = org.hib6498.audio_streaming.track.TrackRole.OWNER
          """)
  Page<TrackEntity> findOwnedBy(@Param("userId") Long userId, Pageable pageable);

  @Query(
      value =
          """
          SELECT t FROM TrackEntity t JOIN t.features f
          WHERE f.userInfo.userId = :userId
            AND f.role = org.hib6498.audio_streaming.track.TrackRole.OWNER
            AND t.trackStatus = :status
          """,
      countQuery =
          """
          SELECT COUNT(t) FROM TrackEntity t JOIN t.features f
          WHERE f.userInfo.userId = :userId
            AND f.role = org.hib6498.audio_streaming.track.TrackRole.OWNER
            AND t.trackStatus = :status
          """)
  Page<TrackEntity> findOwnedByWithStatus(
      @Param("userId") Long userId, @Param("status") TrackStatus status, Pageable pageable);

  /** Tracks with the given status where the user is the owner or a featured artist. */
  @Query(
      value =
          """
          SELECT t FROM TrackEntity t JOIN t.features f
          WHERE f.userInfo.userId = :userId
            AND t.trackStatus = :status
          """,
      countQuery =
          """
          SELECT COUNT(t) FROM TrackEntity t JOIN t.features f
          WHERE f.userInfo.userId = :userId
            AND t.trackStatus = :status
          """)
  Page<TrackEntity> findByArtistWithStatus(
      @Param("userId") Long userId, @Param("status") TrackStatus status, Pageable pageable);

  @Query("SELECT t FROM TrackEntity t JOIN FETCH t.store WHERE t.trackId = :trackId")
  Optional<TrackEntity> findByIdWithStore(@Param("trackId") Long trackId);

  @Query(
      "SELECT t FROM TrackEntity t JOIN FETCH t.features JOIN FETCH t.store WHERE t.trackId = :trackId")
  Optional<TrackEntity> findByIdWithFeatures(@Param("trackId") Long trackId);
}
