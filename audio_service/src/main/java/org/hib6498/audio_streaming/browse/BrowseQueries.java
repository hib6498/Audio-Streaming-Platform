package org.hib6498.audio_streaming.browse;

import java.util.List;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The only place that reads across module tables, because a few public pages are made of two
 * modules' data at once: "which users have a published track" needs users and tracks, and "the
 * published tracks of a playlist, in the order they were added" needs playlist entries and tracks.
 * It selects ids only; the module that owns each kind of row turns them into responses.
 *
 * <p>Plain SQL on purpose: it names tables, so no module has to import another module's entity or
 * repository. Phase 10 (read side) may replace it with projections.
 */
@Component
public class BrowseQueries {
  private static final String ARTISTS_FROM =
      """
      FROM user_info_replica u
      WHERE EXISTS (
          SELECT 1 FROM track_artists f JOIN tracks t ON t.track_id = f.track_id
          WHERE f.user_id = u.user_id AND t.status = :ready)
      """;

  private static final String PLAYLIST_TRACKS_FROM =
      """
      FROM playlist_track pt JOIN tracks t ON t.track_id = pt.track_id
      WHERE pt.playlist_id = :playlistId AND t.status = :ready
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public BrowseQueries(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Users who are the owner or a featured artist on a READY track, by name then id. */
  public Page<Long> artistIds(Pageable pageable) {
    MapSqlParameterSource params = ready();
    List<Long> ids =
        jdbc.queryForList(
            "SELECT u.user_id "
                + ARTISTS_FROM
                + " ORDER BY u.display_name ASC, u.user_id ASC LIMIT :limit OFFSET :offset",
            paged(params, pageable),
            Long.class);
    Long total = jdbc.queryForObject("SELECT COUNT(*) " + ARTISTS_FROM, params, Long.class);
    return new PageImpl<>(ids, pageable, total == null ? 0 : total);
  }

  /** The READY tracks of a playlist, oldest entry first. A track that is not READY is skipped. */
  public Page<Long> readyTrackIdsOfPlaylist(Long playlistId, Pageable pageable) {
    MapSqlParameterSource params = ready().addValue("playlistId", playlistId);
    List<Long> ids =
        jdbc.queryForList(
            "SELECT pt.track_id "
                + PLAYLIST_TRACKS_FROM
                + " ORDER BY pt.added_at ASC, pt.track_id ASC LIMIT :limit OFFSET :offset",
            paged(params, pageable),
            Long.class);
    Long total =
        jdbc.queryForObject("SELECT COUNT(*) " + PLAYLIST_TRACKS_FROM, params, Long.class);
    return new PageImpl<>(ids, pageable, total == null ? 0 : total);
  }

  private static MapSqlParameterSource ready() {
    return new MapSqlParameterSource("ready", TrackStatus.READY.name());
  }

  private static MapSqlParameterSource paged(MapSqlParameterSource params, Pageable pageable) {
    return new MapSqlParameterSource(params.getValues())
        .addValue("limit", pageable.getPageSize())
        .addValue("offset", pageable.getOffset());
  }
}
