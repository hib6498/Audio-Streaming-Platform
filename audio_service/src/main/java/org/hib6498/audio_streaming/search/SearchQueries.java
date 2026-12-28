package org.hib6498.audio_streaming.search;

import java.util.List;
import org.hib6498.audio_streaming.track.domain.TrackStatus;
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

  // The most a search can return from one source, so every result fits in one query and callers
  // page through the list themselves.
  private static final int MAX_MATCHES = 200;
  // Fewer for the matches that are only used to reach related results, as each expands to many.
  private static final int MAX_EXPANDED = 50;
  // Ranking reads every row it is given, so of the titles that merely contain a common word only
  // the newest are ranked. Exact titles and titles starting with the word are looked up apart, so
  // that age does not push the best matches out.
  private static final int RANKED_CANDIDATES = 2000;

  // Typo matching is by far the most expensive part, and on a common word it matches thousands of
  // rows that nobody will reach. It is only worth it when little contains what was typed.
  private static final int ENOUGH_LITERAL_MATCHES = 5;

  private static final String HAS_READY_TRACK =
      """
      EXISTS (
          SELECT 1 FROM track_artists a JOIN tracks r ON r.track_id = a.track_id
          WHERE a.user_id = u.user_id AND r.status = :ready)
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
    if (isShort(term)) return ids(USERS_BY_NAME_PREFIX, params(term, limit));
    useTypoThreshold();
    return ids(USERS_BY_NAME, params(term, limit));
  }

  /**
   * READY tracks: those whose title matches, best first, then the newest tracks of artists whose
   * name matches. Must run inside a transaction.
   */
  List<Long> trackIds(String term) {
    return ids(
        tracksWith(term, fuzzyFor(term))
            + """
            SELECT track_id FROM results
            ORDER BY tier, score DESC, created_at DESC, track_id
            """,
        params(term, 0));
  }

  /**
   * Artists with a READY track: those whose name matches, best first, then the artists on tracks
   * whose title matches. Must run inside a transaction.
   */
  List<Long> artistIds(String term) {
    return ids(
        artistsWith(term, fuzzyFor(term))
            + """
            SELECT m.user_id FROM results m
            JOIN user_info_replica u ON u.user_id = m.user_id
            ORDER BY m.tier, m.score DESC, lower(u.display_name), m.user_id
            """,
        params(term, 0));
  }

  private static String tracksWith(String term, Fuzzy fuzzy) {
    return "WITH title_hits AS ("
        + titleHits(term, fuzzy.titles(), MAX_MATCHES)
        + "), name_hits AS ("
        + nameHits(term, fuzzy.names(), MAX_EXPANDED)
        + "), "
        + """
        by_artist AS (
          SELECT t.track_id, 4 AS tier, CAST(0 AS real) AS score, t.created_at
          FROM name_hits n
          JOIN track_artists a ON a.user_id = n.user_id
          JOIN tracks t ON t.track_id = a.track_id
          WHERE t.status = :ready
          ORDER BY t.created_at DESC, t.track_id
          LIMIT %d
        ), results AS (
          SELECT DISTINCT ON (track_id) track_id, tier, score, created_at
          FROM (SELECT * FROM title_hits UNION ALL SELECT * FROM by_artist) hits
          ORDER BY track_id, tier
        )
        """
            .formatted(MAX_MATCHES);
  }

  private static String artistsWith(String term, Fuzzy fuzzy) {
    return "WITH name_hits AS ("
        + nameHits(term, fuzzy.names(), MAX_MATCHES)
        + "), title_hits AS ("
        + titleHits(term, fuzzy.titles(), MAX_EXPANDED)
        + "), "
        + """
        on_tracks AS (
          SELECT a.user_id, 4 AS tier, CAST(0 AS real) AS score
          FROM title_hits h JOIN track_artists a ON a.track_id = h.track_id
        ), results AS (
          SELECT DISTINCT ON (user_id) user_id, tier, score
          FROM (SELECT * FROM name_hits UNION ALL SELECT * FROM on_tracks) hits
          ORDER BY user_id, tier
        )
        """;
  }

  private static String titleHits(String term, boolean fuzzy, int cap) {
    String column = "lower(t.title)";
    // similar titles can only be told apart by scoring them all
    String source =
        fuzzy
            ? "tracks t WHERE t.status = :ready AND " + matches(term, column, true)
            : "(" + titleCandidates(term, cap) + ") t";
    return "SELECT t.track_id, "
        + tier(column)
        + " AS tier, word_similarity(:term, "
        + column
        + ") AS score, t.created_at FROM "
        + source
        + " ORDER BY tier, score DESC, t.created_at DESC, t.track_id LIMIT "
        + cap;
  }

  private static String titleCandidates(String term, int cap) {
    String column = "lower(t.title)";
    return newestTitles(column + " = :term", cap)
        + " UNION "
        + newestTitles(column + " LIKE :prefix ESCAPE '\\'", cap)
        + " UNION "
        + newestTitles(matches(term, column, false), RANKED_CANDIDATES);
  }

  private static String newestTitles(String condition, int limit) {
    return "(SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = :ready AND "
        + condition
        + " ORDER BY t.created_at DESC, t.track_id DESC LIMIT "
        + limit
        + ")";
  }

  private static String nameHits(String term, boolean fuzzy, int cap) {
    String column = "lower(u.display_name)";
    return "SELECT u.user_id, "
        + tier(column)
        + " AS tier, word_similarity(:term, "
        + column
        + ") AS score FROM user_info_replica u WHERE "
        + matches(term, column, fuzzy)
        + " AND "
        + HAS_READY_TRACK
        + " ORDER BY tier, score DESC, "
        + column
        + ", u.user_id LIMIT "
        + cap;
  }

  private static String matches(String term, String column, boolean fuzzy) {
    if (isShort(term)) return column + " LIKE :prefix ESCAPE '\\'";
    String contains = column + " LIKE :contains ESCAPE '\\'";
    return fuzzy ? "(" + contains + " OR :term <% " + column + ")" : contains;
  }

  /** Exact, then starts with, then contains, then only similar. */
  private static String tier(String column) {
    return "CASE WHEN "
        + column
        + " = :term THEN 0 WHEN "
        + column
        + " LIKE :prefix ESCAPE '\\' THEN 1 WHEN "
        + column
        + " LIKE :contains ESCAPE '\\' THEN 2 ELSE 3 END";
  }

  private record Fuzzy(boolean titles, boolean names) {}

  private static boolean isShort(String term) {
    return term.codePointCount(0, term.length()) < 3;
  }

  /** Which of the two kinds of match need typo tolerance for this term. */
  private Fuzzy fuzzyFor(String term) {
    if (isShort(term)) return new Fuzzy(false, false);
    boolean titles =
        hasFewLiteralMatches(
            "SELECT 1 FROM tracks t WHERE t.status = :ready"
                + " AND lower(t.title) LIKE :contains ESCAPE '\\'",
            term);
    boolean names =
        hasFewLiteralMatches(
            "SELECT 1 FROM user_info_replica u WHERE lower(u.display_name)"
                + " LIKE :contains ESCAPE '\\' AND "
                + HAS_READY_TRACK,
            term);
    if (titles || names) useTypoThreshold();
    return new Fuzzy(titles, names);
  }

  private boolean hasFewLiteralMatches(String matching, String term) {
    String sql = "SELECT COUNT(*) FROM (" + matching + " LIMIT :limit) found";
    return count(sql, params(term, ENOUGH_LITERAL_MATCHES)) < ENOUGH_LITERAL_MATCHES;
  }

  private void useTypoThreshold() {
    jdbc.queryForObject(
        "SELECT set_config('pg_trgm.word_similarity_threshold', :threshold, true)",
        new MapSqlParameterSource("threshold", TYPO_THRESHOLD),
        String.class);
  }

  private List<Long> ids(String sql, MapSqlParameterSource params) {
    return jdbc.queryForList(sql, params, Long.class);
  }

  private long count(String sql, MapSqlParameterSource params) {
    Long total = jdbc.queryForObject(sql, params, Long.class);
    return total == null ? 0 : total;
  }

  private static MapSqlParameterSource params(String term, int limit) {
    String literal = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return new MapSqlParameterSource("term", term)
        .addValue("prefix", literal + "%")
        .addValue("contains", "%" + literal + "%")
        .addValue("limit", limit)
        .addValue("ready", TrackStatus.READY.name());
  }
}
