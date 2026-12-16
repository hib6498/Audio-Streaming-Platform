-- Phase 10: indexes for the read side. Measured with scripts/perf (PostgreSQL 16, 300k tracks of
-- which 80% READY, 20k users, 375k track_artists rows, 450k playlist entries):
--
--   public feed, page 1           54 ms   ->  0.06 ms   (was: parallel seq scan + sort)
--   public feed, page 500        110 ms   ->  5 ms
--   tracks of a busy artist       53 ms   ->  4 ms
--   artists page 1               205 ms   ->  5 ms      (generic plan, bound parameters)
--
-- The feed total and the artists total/deep pages still scan (about 30 and 250 ms at that size);
-- see section 14 of the refactoring plan.

-- The public feed and every "tracks with this status, newest first" page: the index delivers the
-- rows already in the order the page needs, so a page costs its own size, not the table's.
-- A plain composite index, not a partial one for READY, so it is also used when the status is a
-- bound parameter.
CREATE INDEX ix_tracks_status_newest ON tracks (status, created_at DESC, track_id DESC);

-- "Tracks of this user": (user_id, track_id) answers it, and the join to tracks, from the index
-- alone. It makes the one-column ix_track_artists_user redundant.
CREATE INDEX ix_track_artists_user_track ON track_artists (user_id, track_id);
DROP INDEX ix_track_artists_user;

-- The artists page is ordered by display name: walking this index in order finds the first page of
-- artists after a few lookups instead of sorting every user.
CREATE INDEX ix_user_info_replica_display_name ON user_info_replica (display_name, user_id);
