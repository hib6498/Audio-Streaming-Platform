package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The read queries must be able to use their indexes (Phase 10). Each statement below is what a
 * list screen sends to PostgreSQL (as Hibernate or {@code BrowseQueries} writes it); it is run
 * through EXPLAIN with sequential scans and sorting switched off, so the plan can only contain a
 * scan or a sort if no index could do the job. The tables are nearly empty here, so this proves
 * that an index is usable, not how fast it is: for numbers see scripts/perf. If you change one of
 * these queries or drop an index, this test tells you before production does.
 */
class ReadSidePlansTest extends AbstractIntegrationTest {

  @Autowired DataSource dataSource;

  private static final String FEED =
      "select t.track_id from tracks t where t.status = 'READY' "
          + "order by t.created_at desc, t.track_id desc limit 20 offset 10000";

  private static final String ARTIST_TRACKS =
      "select t.track_id from tracks t join track_artists f on f.track_id = t.track_id "
          + "where f.user_id = 1 and t.status = 'READY' "
          + "order by t.created_at desc, t.track_id desc limit 20";

  private static final String OWN_TRACKS =
      "select t.track_id from tracks t join track_artists f on f.track_id = t.track_id "
          + "where f.user_id = 1 and f.role = 'OWNER' "
          + "order by t.created_at desc, t.track_id desc limit 20";

  private static final String ARTISTS =
      "select u.user_id from user_info_replica u where exists ("
          + "select 1 from track_artists f join tracks t on t.track_id = f.track_id "
          + "where f.user_id = u.user_id and t.status = 'READY') "
          + "order by u.display_name asc, u.user_id asc limit 20";

  private static final String PLAYLIST_TRACKS =
      "select pt.track_id from playlist_track pt join tracks t on t.track_id = pt.track_id "
          + "where pt.playlist_id = 1 and t.status = 'READY' "
          + "order by pt.added_at asc, pt.track_id asc limit 20";

  private static final String PLAYLISTS_OF_USER =
      "select p.playlist_id from playlist p where p.user_id = 1 order by p.created_at desc limit 20";

  @Test
  void the_public_feed_walks_the_status_index_in_order_with_no_sort_and_no_table_scan()
      throws SQLException {
    String plan = plan(FEED);

    assertThat(plan).contains("ix_tracks_status_newest");
    assertThat(plan).doesNotContain("Seq Scan").doesNotContain("Sort");
  }

  @Test
  void the_artists_page_walks_the_display_name_index_with_no_table_scan()
      throws SQLException {
    String plan = plan(ARTISTS);

    assertThat(plan).contains("ix_user_info_replica_display_name");
    assertThat(plan).doesNotContain("Seq Scan");
  }

  @Test
  void the_other_list_queries_need_no_table_scan() throws SQLException {
    assertThat(plan(ARTIST_TRACKS)).as("tracks of an artist").doesNotContain("Seq Scan");
    assertThat(plan(OWN_TRACKS)).as("own tracks").doesNotContain("Seq Scan");
    assertThat(plan(PLAYLIST_TRACKS)).as("tracks of a playlist").doesNotContain("Seq Scan");
    assertThat(plan(PLAYLISTS_OF_USER)).as("playlists of a user").doesNotContain("Seq Scan");
  }

  @Test
  void the_read_side_indexes_exist_and_the_one_they_replace_is_gone() throws SQLException {
    List<String> valid = new ArrayList<>();
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet rows =
            statement.executeQuery(
                "select c.relname from pg_index i join pg_class c on c.oid = i.indexrelid "
                    + "where i.indisvalid")) {
      while (rows.next()) valid.add(rows.getString(1));
    }

    assertThat(valid)
        .contains(
            "ix_tracks_status_newest",
            "ix_track_artists_user_track",
            "ix_user_info_replica_display_name")
        .doesNotContain("ix_track_artists_user");
  }

  /** The plan with sequential scans and sorting switched off for this connection only. */
  private String plan(String sql) throws SQLException {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute("set enable_seqscan = off");
      statement.execute("set enable_sort = off");
      try (ResultSet rows = statement.executeQuery("explain " + sql)) {
        StringBuilder plan = new StringBuilder();
        while (rows.next()) plan.append(rows.getString(1)).append('\n');
        return plan.toString();
      } finally {
        statement.execute("reset enable_seqscan");
        statement.execute("reset enable_sort");
      }
    }
  }
}
