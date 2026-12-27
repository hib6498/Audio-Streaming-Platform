# Measuring the read side

`seed.sql` fills an audio_service database with a realistic data set and `explain.sql` prints the
plan and timing of every list screen's query. Use them before and after a change to a query or an
index, and at the size you expect in production (the defaults are 300k tracks, 20k users).

```
docker run -d --name perf -e POSTGRES_PASSWORD=perf -p 5433:5432 postgres:16
createdb -h localhost -p 5433 -U postgres audio
# apply the migrations in order (V1 ... V11), then:
psql -h localhost -p 5433 -U postgres -d audio -f scripts/perf/seed.sql
psql -h localhost -p 5433 -U postgres -d audio -f scripts/perf/explain.sql | grep -E '^===|Execution Time|Scan'
```

Smaller or larger data: `-v tracks=1000000 -v users=50000` on the `seed.sql` line.

What to look for: a `Seq Scan on tracks` under a feed or artist page is the bad sign; the good one
is `Index Scan using ix_tracks_status_newest` with no `Sort`. Numbers from the first measurement are
in `V11__read_side_indexes.sql` and in section 14 of the refactoring plan.

Production hint: on SSD storage set `random_page_cost = 1.1` (PostgreSQL's default of 4 assumes a
spinning disk and makes the planner avoid indexes it should use).

`search.sql` does the same for the search suggestions: `psql -h localhost -p 5433 -U postgres -d audio -f scripts/perf/search.sql`.

`measure.py` times the public read endpoints over HTTP and counts the SQL statements each request
runs. Point the audio service at a seeded database, then run `python3 scripts/perf/measure.py`.
Seeded tracks have no `stream_key`, so set one before measuring stream URLs:

```sql
UPDATE tracks SET stream_key = 'tracks/' || track_id || '/audio.ogg' WHERE status = 'READY';
```
