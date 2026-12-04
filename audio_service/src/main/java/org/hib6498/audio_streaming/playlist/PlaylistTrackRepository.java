package org.hib6498.audio_streaming.playlist;

import java.sql.Timestamp;
import org.hib6498.audio_streaming.track.TrackEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaylistTrackRepository
    extends JpaRepository<PlaylistTrackEntity, PlaylistTrackKey> {

  /**
   * The READY tracks of a playlist in the order they were added. The order is part of the query, so
   * the caller passes an unsorted {@link Pageable}.
   */
  @Query(
      value =
          """
          SELECT t FROM PlaylistTrackEntity pt JOIN pt.track t
          WHERE pt.key.playlistId = :playlistId
            AND t.trackStatus = org.hib6498.audio_streaming.track.TrackStatus.READY
          ORDER BY pt.addedAt ASC, t.trackId ASC
          """,
      countQuery =
          """
          SELECT COUNT(pt) FROM PlaylistTrackEntity pt JOIN pt.track t
          WHERE pt.key.playlistId = :playlistId
            AND t.trackStatus = org.hib6498.audio_streaming.track.TrackStatus.READY
          """)
  Page<TrackEntity> findReadyTracks(@Param("playlistId") Long playlistId, Pageable pageable);

  /**
   * Adds the entry unless it is already there, and reports whether it was added. One statement, so
   * two callers adding the same track at once cannot trip over each other's primary key.
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO playlist_track (playlist_id, track_id, added_at)
          VALUES (:playlistId, :trackId, :addedAt)
          ON CONFLICT (playlist_id, track_id) DO NOTHING
          """,
      nativeQuery = true)
  int addIfAbsent(
      @Param("playlistId") Long playlistId,
      @Param("trackId") Long trackId,
      @Param("addedAt") Timestamp addedAt);

  @Modifying
  @Query(
      "DELETE FROM PlaylistTrackEntity pt "
          + "WHERE pt.key.playlistId = :playlistId AND pt.key.trackId = :trackId")
  int deleteEntry(@Param("playlistId") Long playlistId, @Param("trackId") Long trackId);

  @Modifying
  @Query("DELETE FROM PlaylistTrackEntity pt WHERE pt.key.playlistId = :playlistId")
  int deleteAllOfPlaylist(@Param("playlistId") Long playlistId);

  void deleteAllByTrack(TrackEntity track);
}
