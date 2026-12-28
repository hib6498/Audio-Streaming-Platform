-- The ranked queries behind the public search, as SearchQueries builds them (keep the two in
-- step). Run after seed.sql:  psql -d audio -f search.sql
-- seed.sql titles all start "Track", so that term is the worst case; change some titles and names
-- to real words to see a realistic spread.

SET pg_trgm.word_similarity_threshold = 0.4;
\timing on

\echo === tracks: a word that matches a lot
EXPLAIN (ANALYZE, TIMING OFF)
WITH title_hits AS (SELECT t.track_id, CASE WHEN lower(t.title) = 'track' THEN 0 WHEN lower(t.title) LIKE 'track%' ESCAPE '\' THEN 1 WHEN lower(t.title) LIKE '%track%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('track', lower(t.title)) AS score, t.created_at FROM ((SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = 'READY' AND lower(t.title) = 'track' ORDER BY t.created_at DESC, t.track_id DESC LIMIT 200) UNION (SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = 'READY' AND lower(t.title) LIKE 'track%' ESCAPE '\' ORDER BY t.created_at DESC, t.track_id DESC LIMIT 200) UNION (SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = 'READY' AND lower(t.title) LIKE '%track%' ESCAPE '\' ORDER BY t.created_at DESC, t.track_id DESC LIMIT 2000)) t ORDER BY tier, score DESC, t.created_at DESC, t.track_id LIMIT 200), name_hits AS (SELECT u.user_id, CASE WHEN lower(u.display_name) = 'track' THEN 0 WHEN lower(u.display_name) LIKE 'track%' ESCAPE '\' THEN 1 WHEN lower(u.display_name) LIKE '%track%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('track', lower(u.display_name)) AS score FROM user_info_replica u WHERE (lower(u.display_name) LIKE '%track%' ESCAPE '\' OR 'track' <% lower(u.display_name)) AND EXISTS (
    SELECT 1 FROM track_artists a JOIN tracks r ON r.track_id = a.track_id
    WHERE a.user_id = u.user_id AND r.status = 'READY')
 ORDER BY tier, score DESC, lower(u.display_name), u.user_id LIMIT 50), by_artist AS (
  SELECT t.track_id, 4 AS tier, CAST(0 AS real) AS score, t.created_at
  FROM name_hits n
  JOIN track_artists a ON a.user_id = n.user_id
  JOIN tracks t ON t.track_id = a.track_id
  WHERE t.status = 'READY'
  ORDER BY t.created_at DESC, t.track_id
  LIMIT 200
), results AS (
  SELECT DISTINCT ON (track_id) track_id, tier, score, created_at
  FROM (SELECT * FROM title_hits UNION ALL SELECT * FROM by_artist) hits
  ORDER BY track_id, tier
)
SELECT track_id FROM results
ORDER BY tier, score DESC, created_at DESC, track_id;

\echo === artists: a word that matches a lot
EXPLAIN (ANALYZE, TIMING OFF)
WITH name_hits AS (SELECT u.user_id, CASE WHEN lower(u.display_name) = 'track' THEN 0 WHEN lower(u.display_name) LIKE 'track%' ESCAPE '\' THEN 1 WHEN lower(u.display_name) LIKE '%track%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('track', lower(u.display_name)) AS score FROM user_info_replica u WHERE (lower(u.display_name) LIKE '%track%' ESCAPE '\' OR 'track' <% lower(u.display_name)) AND EXISTS (
    SELECT 1 FROM track_artists a JOIN tracks r ON r.track_id = a.track_id
    WHERE a.user_id = u.user_id AND r.status = 'READY')
 ORDER BY tier, score DESC, lower(u.display_name), u.user_id LIMIT 200), title_hits AS (SELECT t.track_id, CASE WHEN lower(t.title) = 'track' THEN 0 WHEN lower(t.title) LIKE 'track%' ESCAPE '\' THEN 1 WHEN lower(t.title) LIKE '%track%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('track', lower(t.title)) AS score, t.created_at FROM ((SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = 'READY' AND lower(t.title) = 'track' ORDER BY t.created_at DESC, t.track_id DESC LIMIT 50) UNION (SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = 'READY' AND lower(t.title) LIKE 'track%' ESCAPE '\' ORDER BY t.created_at DESC, t.track_id DESC LIMIT 50) UNION (SELECT t.track_id, t.title, t.created_at FROM tracks t WHERE t.status = 'READY' AND lower(t.title) LIKE '%track%' ESCAPE '\' ORDER BY t.created_at DESC, t.track_id DESC LIMIT 2000)) t ORDER BY tier, score DESC, t.created_at DESC, t.track_id LIMIT 50), on_tracks AS (
  SELECT a.user_id, 4 AS tier, CAST(0 AS real) AS score
  FROM title_hits h JOIN track_artists a ON a.track_id = h.track_id
), results AS (
  SELECT DISTINCT ON (user_id) user_id, tier, score
  FROM (SELECT * FROM name_hits UNION ALL SELECT * FROM on_tracks) hits
  ORDER BY user_id, tier
)
SELECT m.user_id FROM results m
JOIN user_info_replica u ON u.user_id = m.user_id
ORDER BY m.tier, m.score DESC, lower(u.display_name), m.user_id;

\echo === tracks: a typo
EXPLAIN (ANALYZE, TIMING OFF)
WITH title_hits AS (SELECT t.track_id, CASE WHEN lower(t.title) = 'trakc' THEN 0 WHEN lower(t.title) LIKE 'trakc%' ESCAPE '\' THEN 1 WHEN lower(t.title) LIKE '%trakc%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('trakc', lower(t.title)) AS score, t.created_at FROM tracks t WHERE t.status = 'READY' AND (lower(t.title) LIKE '%trakc%' ESCAPE '\' OR 'trakc' <% lower(t.title)) ORDER BY tier, score DESC, t.created_at DESC, t.track_id LIMIT 200), name_hits AS (SELECT u.user_id, CASE WHEN lower(u.display_name) = 'trakc' THEN 0 WHEN lower(u.display_name) LIKE 'trakc%' ESCAPE '\' THEN 1 WHEN lower(u.display_name) LIKE '%trakc%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('trakc', lower(u.display_name)) AS score FROM user_info_replica u WHERE (lower(u.display_name) LIKE '%trakc%' ESCAPE '\' OR 'trakc' <% lower(u.display_name)) AND EXISTS (
    SELECT 1 FROM track_artists a JOIN tracks r ON r.track_id = a.track_id
    WHERE a.user_id = u.user_id AND r.status = 'READY')
 ORDER BY tier, score DESC, lower(u.display_name), u.user_id LIMIT 50), by_artist AS (
  SELECT t.track_id, 4 AS tier, CAST(0 AS real) AS score, t.created_at
  FROM name_hits n
  JOIN track_artists a ON a.user_id = n.user_id
  JOIN tracks t ON t.track_id = a.track_id
  WHERE t.status = 'READY'
  ORDER BY t.created_at DESC, t.track_id
  LIMIT 200
), results AS (
  SELECT DISTINCT ON (track_id) track_id, tier, score, created_at
  FROM (SELECT * FROM title_hits UNION ALL SELECT * FROM by_artist) hits
  ORDER BY track_id, tier
)
SELECT track_id FROM results
ORDER BY tier, score DESC, created_at DESC, track_id;

\echo === artists: a typo
EXPLAIN (ANALYZE, TIMING OFF)
WITH name_hits AS (SELECT u.user_id, CASE WHEN lower(u.display_name) = 'trakc' THEN 0 WHEN lower(u.display_name) LIKE 'trakc%' ESCAPE '\' THEN 1 WHEN lower(u.display_name) LIKE '%trakc%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('trakc', lower(u.display_name)) AS score FROM user_info_replica u WHERE (lower(u.display_name) LIKE '%trakc%' ESCAPE '\' OR 'trakc' <% lower(u.display_name)) AND EXISTS (
    SELECT 1 FROM track_artists a JOIN tracks r ON r.track_id = a.track_id
    WHERE a.user_id = u.user_id AND r.status = 'READY')
 ORDER BY tier, score DESC, lower(u.display_name), u.user_id LIMIT 200), title_hits AS (SELECT t.track_id, CASE WHEN lower(t.title) = 'trakc' THEN 0 WHEN lower(t.title) LIKE 'trakc%' ESCAPE '\' THEN 1 WHEN lower(t.title) LIKE '%trakc%' ESCAPE '\' THEN 2 ELSE 3 END AS tier, word_similarity('trakc', lower(t.title)) AS score, t.created_at FROM tracks t WHERE t.status = 'READY' AND (lower(t.title) LIKE '%trakc%' ESCAPE '\' OR 'trakc' <% lower(t.title)) ORDER BY tier, score DESC, t.created_at DESC, t.track_id LIMIT 50), on_tracks AS (
  SELECT a.user_id, 4 AS tier, CAST(0 AS real) AS score
  FROM title_hits h JOIN track_artists a ON a.track_id = h.track_id
), results AS (
  SELECT DISTINCT ON (user_id) user_id, tier, score
  FROM (SELECT * FROM name_hits UNION ALL SELECT * FROM on_tracks) hits
  ORDER BY user_id, tier
)
SELECT m.user_id FROM results m
JOIN user_info_replica u ON u.user_id = m.user_id
ORDER BY m.tier, m.score DESC, lower(u.display_name), m.user_id;
