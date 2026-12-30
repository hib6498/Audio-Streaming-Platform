package org.hib6498.engagement.plays;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PlayRepository {
  private final JdbcTemplate jdbc;

  public PlayRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** False if this play was already recorded. */
  public boolean add(UUID playId, long trackId, Long userId) {
    return jdbc.update(
            "INSERT INTO play_event (play_id, track_id, user_id) VALUES (?, ?, ?)"
                + " ON CONFLICT (play_id) DO NOTHING",
            playId,
            trackId,
            userId)
        == 1;
  }

  public void remember(long userId, long trackId) {
    jdbc.update(
        "INSERT INTO recently_played (user_id, track_id) VALUES (?, ?)"
            + " ON CONFLICT (user_id, track_id) DO UPDATE SET played_at = now()",
        userId,
        trackId);
  }

  /**
   * Marks up to {@code limit} waiting plays as counted and returns their track ids. Rows another
   * instance is working on are skipped, so no play is counted twice.
   */
  public List<Long> claimUncounted(int limit) {
    return jdbc.queryForList(
        "WITH batch AS (SELECT play_id FROM play_event WHERE NOT counted"
            + " ORDER BY played_at LIMIT ? FOR UPDATE SKIP LOCKED)"
            + " UPDATE play_event SET counted = true FROM batch"
            + " WHERE play_event.play_id = batch.play_id RETURNING play_event.track_id",
        Long.class,
        limit);
  }

  public int removeCountedOlderThan(int days) {
    return jdbc.update(
        "DELETE FROM play_event"
            + " WHERE counted AND played_at < now() - make_interval(days => ?)",
        days);
  }

  public List<Long> recentlyPlayed(long userId, int limit, long offset) {
    return jdbc.queryForList(
        "SELECT track_id FROM recently_played WHERE user_id = ?"
            + " ORDER BY played_at DESC, track_id DESC LIMIT ? OFFSET ?",
        Long.class,
        userId,
        limit,
        offset);
  }

  public long countRecentlyPlayed(long userId) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM recently_played WHERE user_id = ?", Long.class, userId);
  }

  public void removeTrack(long trackId) {
    jdbc.update("DELETE FROM play_event WHERE track_id = ?", trackId);
    jdbc.update("DELETE FROM recently_played WHERE track_id = ?", trackId);
  }
}
