-- The statements behind every list screen, with their plans and timings. Run after seed.sql:
--
--   psql -d audio -f explain.sql
--
-- "Generic plan" runs use bound parameters the way a JDBC prepared statement does after a few
-- calls; they are the pessimistic case. Compare the Execution Time lines before and after a
-- change. Run on production-like hardware: the numbers depend on random_page_cost (use 1.1 on SSD).
\pset format unaligned
\pset tuples_only on

PREPARE feed(text, int, int) AS
  SELECT * FROM tracks WHERE status = $1 ORDER BY created_at DESC, track_id DESC LIMIT $2 OFFSET $3;
PREPARE feed_total(text) AS SELECT count(*) FROM tracks WHERE status = $1;
PREPARE artist_tracks(bigint, text, int) AS
  SELECT t.* FROM tracks t JOIN track_artists f ON f.track_id = t.track_id
  WHERE f.user_id = $1 AND t.status = $2 ORDER BY t.created_at DESC, t.track_id DESC LIMIT $3;
PREPARE own_tracks(bigint, text, int) AS
  SELECT t.* FROM tracks t JOIN track_artists f ON f.track_id = t.track_id
  WHERE f.user_id = $1 AND f.role = 'OWNER' AND t.status = $2 ORDER BY t.created_at DESC, t.track_id DESC LIMIT $3;
PREPARE artists_page(text, int, int) AS
  SELECT u.user_id FROM user_info_replica u
  WHERE EXISTS (SELECT 1 FROM track_artists f JOIN tracks t ON t.track_id = f.track_id
                WHERE f.user_id = u.user_id AND t.status = $1)
  ORDER BY u.display_name ASC, u.user_id ASC LIMIT $2 OFFSET $3;
PREPARE artists_total(text) AS
  SELECT count(*) FROM user_info_replica u
  WHERE EXISTS (SELECT 1 FROM track_artists f JOIN tracks t ON t.track_id = f.track_id
                WHERE f.user_id = u.user_id AND t.status = $1);

SET plan_cache_mode = force_generic_plan;

\echo === public feed, page 1
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE feed('READY', 20, 0);
\echo === public feed, page 500
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE feed('READY', 20, 10000);
\echo === public feed, total
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE feed_total('READY');
\echo === tracks of a busy artist (user 1 has the most)
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE artist_tracks(1, 'READY', 20);
\echo === tracks of a typical artist
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE artist_tracks(5000, 'READY', 20);
\echo === own tracks with a status
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE own_tracks(5000, 'READY', 20);
\echo === artists, page 1
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE artists_page('READY', 20, 0);
\echo === artists, page 500
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE artists_page('READY', 20, 10000);
\echo === artists, total
EXPLAIN (ANALYZE, TIMING OFF) EXECUTE artists_total('READY');

RESET plan_cache_mode;
\echo === tracks of the biggest playlist
SELECT playlist_id AS big FROM playlist_track GROUP BY 1 ORDER BY count(*) DESC LIMIT 1 \gset
EXPLAIN (ANALYZE, TIMING OFF)
  SELECT pt.track_id FROM playlist_track pt JOIN tracks t ON t.track_id = pt.track_id
  WHERE pt.playlist_id = :big AND t.status = 'READY' ORDER BY pt.added_at ASC, pt.track_id ASC LIMIT 20;
\echo === playlists of a user
EXPLAIN (ANALYZE, TIMING OFF) SELECT * FROM playlist WHERE user_id = 5000 ORDER BY created_at DESC LIMIT 20;
