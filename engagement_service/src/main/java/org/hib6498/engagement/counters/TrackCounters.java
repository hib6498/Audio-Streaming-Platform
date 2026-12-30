package org.hib6498.engagement.counters;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Per-track totals, kept so that reading one never means counting rows. They are changed in place,
 * so concurrent requests cannot lose each other's updates, and only as part of the caller's
 * transaction, so that a total always agrees with what it counts.
 */
@Service
public class TrackCounters {
  private final NamedParameterJdbcTemplate jdbc;

  public TrackCounters(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void addLike(long trackId) {
    jdbc.update(
        "INSERT INTO track_stats (track_id, like_count) VALUES (:track, 1)"
            + " ON CONFLICT (track_id) DO UPDATE SET like_count = track_stats.like_count + 1",
        Map.of("track", trackId));
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void removeLike(long trackId) {
    jdbc.update(
        "UPDATE track_stats SET like_count = like_count - 1 WHERE track_id = :track",
        Map.of("track", trackId));
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void addPlays(long trackId, long plays) {
    jdbc.update(
        "INSERT INTO track_stats (track_id, play_count) VALUES (:track, :plays)"
            + " ON CONFLICT (track_id)"
            + " DO UPDATE SET play_count = track_stats.play_count + excluded.play_count",
        Map.of("track", trackId, "plays", plays));
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void remove(long trackId) {
    jdbc.update("DELETE FROM track_stats WHERE track_id = :track", Map.of("track", trackId));
  }

  /** Tracks with nothing counted are absent from the result. */
  public Map<Long, Counts> of(List<Long> trackIds) {
    Map<Long, Counts> counts = new HashMap<>();
    jdbc.query(
        "SELECT track_id, like_count, play_count FROM track_stats WHERE track_id IN (:tracks)",
        Map.of("tracks", trackIds),
        row -> {
          counts.put(
              row.getLong("track_id"),
              new Counts(row.getLong("like_count"), row.getLong("play_count")));
        });
    return counts;
  }
}
