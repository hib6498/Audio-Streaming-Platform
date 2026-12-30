package org.hib6498.engagement.likes;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LikeRepository {
  private final NamedParameterJdbcTemplate jdbc;

  public LikeRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** False if the like was already there. */
  public boolean add(long userId, long trackId) {
    return jdbc.update(
            "INSERT INTO track_like (user_id, track_id) VALUES (:user, :track)"
                + " ON CONFLICT (user_id, track_id) DO NOTHING",
            Map.of("user", userId, "track", trackId))
        == 1;
  }

  /** False if there was no like. */
  public boolean remove(long userId, long trackId) {
    return jdbc.update(
            "DELETE FROM track_like WHERE user_id = :user AND track_id = :track",
            Map.of("user", userId, "track", trackId))
        == 1;
  }

  public Set<Long> likedAmong(long userId, List<Long> trackIds) {
    return new HashSet<>(
        jdbc.queryForList(
            "SELECT track_id FROM track_like WHERE user_id = :user AND track_id IN (:tracks)",
            Map.of("user", userId, "tracks", trackIds),
            Long.class));
  }

  public List<Long> likedBy(long userId, int limit, long offset) {
    return jdbc.queryForList(
        "SELECT track_id FROM track_like WHERE user_id = :user"
            + " ORDER BY created_at DESC, track_id DESC LIMIT :limit OFFSET :offset",
        new MapSqlParameterSource()
            .addValue("user", userId)
            .addValue("limit", limit)
            .addValue("offset", offset),
        Long.class);
  }

  public long countLikedBy(long userId) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM track_like WHERE user_id = :user",
        Map.of("user", userId),
        Long.class);
  }

  public void removeTrack(long trackId) {
    jdbc.update("DELETE FROM track_like WHERE track_id = :track", Map.of("track", trackId));
  }
}
