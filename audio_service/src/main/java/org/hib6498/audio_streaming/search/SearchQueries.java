package org.hib6498.audio_streaming.search;

import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Plain SQL, selecting ids only; the module that owns the rows turns them into responses. Every
 * expression on a column must stay spelled as its index is, or the index is not used.
 */
@Component
public class SearchQueries {
  // The pg_trgm default (0.6) misses common typos in short names.
  private static final String TYPO_THRESHOLD = "0.4";

  private static final String USERS_BY_USERNAME =
      """
      SELECT user_id FROM user_info_replica
      WHERE lower(username) LIKE :prefix ESCAPE '\\'
      ORDER BY lower(username) <> :term, lower(username), user_id
      LIMIT :limit
      """;

  private static final String USERS_BY_NAME_PREFIX =
      """
      SELECT user_id FROM user_info_replica
      WHERE lower(display_name) LIKE :prefix ESCAPE '\\'
      ORDER BY lower(display_name) <> :term, lower(display_name), user_id
      LIMIT :limit
      """;

  private static final String USERS_BY_NAME =
      """
      SELECT user_id FROM user_info_replica
      WHERE lower(display_name) LIKE :contains ESCAPE '\\'
         OR :term <% lower(display_name)
      ORDER BY
        CASE
          WHEN lower(display_name) = :term THEN 0
          WHEN lower(display_name) LIKE :prefix ESCAPE '\\' THEN 1
          WHEN lower(display_name) LIKE :contains ESCAPE '\\' THEN 2
          ELSE 3
        END,
        word_similarity(:term, lower(display_name)) DESC,
        lower(display_name),
        user_id
      LIMIT :limit
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public SearchQueries(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  List<Long> userIdsByUsername(String term, int limit) {
    return ids(USERS_BY_USERNAME, params(term, limit));
  }

  /** Must run inside a transaction: the typo threshold is set for that transaction only. */
  List<Long> userIdsByName(String term, int limit) {
    if (term.codePointCount(0, term.length()) < 3) {
      return ids(USERS_BY_NAME_PREFIX, params(term, limit));
    }
    jdbc.queryForObject(
        "SELECT set_config('pg_trgm.word_similarity_threshold', :threshold, true)",
        new MapSqlParameterSource("threshold", TYPO_THRESHOLD),
        String.class);
    return ids(USERS_BY_NAME, params(term, limit));
  }

  private List<Long> ids(String sql, MapSqlParameterSource params) {
    return jdbc.queryForList(sql, params, Long.class);
  }

  private static MapSqlParameterSource params(String term, int limit) {
    String literal = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return new MapSqlParameterSource("term", term)
        .addValue("prefix", literal + "%")
        .addValue("contains", "%" + literal + "%")
        .addValue("limit", limit);
  }
}
