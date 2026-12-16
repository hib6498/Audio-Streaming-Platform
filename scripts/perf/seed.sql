-- Fills an audio_service database (migrations applied, tables empty) with a realistic data set, for
-- measuring the read queries with scripts/perf/explain.sql. Never run it against real data.
--
--   psql -d audio -v users=20000 -v tracks=300000 -v playlists=30000 -v entries=450000 -f seed.sql
--
-- Artists are skewed on purpose: a few have thousands of tracks, most have a handful.
\if :{?users}   \else \set users 20000   \endif
\if :{?tracks}  \else \set tracks 300000  \endif
\if :{?playlists} \else \set playlists 30000 \endif
\if :{?entries} \else \set entries 450000 \endif

INSERT INTO user_info_replica (user_id, username, display_name, profile_pic)
SELECT g, 'user' || g, 'Name ' || md5(g::text), '' FROM generate_series(1, :users) g;

INSERT INTO tracks (track_id, title, status, created_at)
SELECT g, 'Track ' || g,
       CASE WHEN r < 0.80 THEN 'READY' WHEN r < 0.88 THEN 'DRAFT' WHEN r < 0.95 THEN 'ENCODING' ELSE 'FAILED' END,
       now() - (random() * interval '3 years')
FROM (SELECT g, random() AS r FROM generate_series(1, :tracks) g) s;

INSERT INTO track_artists (track_id, user_id, role)
SELECT g, 1 + floor(power(random(), 2) * (:users - 1))::bigint, 'OWNER' FROM generate_series(1, :tracks) g;

INSERT INTO track_artists (track_id, user_id, role)
SELECT g, 1 + floor(random() * (:users - 1))::bigint, 'FEATURE'
FROM generate_series(1, :tracks) g WHERE random() < 0.25
ON CONFLICT DO NOTHING;

INSERT INTO playlist (playlist_id, title, created_at, user_id)
SELECT g, 'List ' || g, now() - (random() * interval '2 years'), 1 + floor(random() * (:users - 1))::bigint
FROM generate_series(1, :playlists) g;

INSERT INTO playlist_track (playlist_id, track_id, added_at)
SELECT 1 + floor(random() * (:playlists - 1))::bigint, 1 + floor(random() * (:tracks - 1))::bigint,
       now() - (random() * interval '1 year')
FROM generate_series(1, :entries)
ON CONFLICT DO NOTHING;

VACUUM (ANALYZE);
