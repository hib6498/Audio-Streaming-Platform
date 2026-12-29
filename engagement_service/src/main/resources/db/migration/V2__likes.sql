CREATE TABLE track_like (
    user_id    bigint      NOT NULL,
    track_id   bigint      NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, track_id)
);

-- a user's liked songs, newest first
CREATE INDEX ix_track_like_user_recent ON track_like (user_id, created_at DESC, track_id DESC);
-- removing everything about a deleted track
CREATE INDEX ix_track_like_track ON track_like (track_id);

-- kept beside the rows so that reading a count never means counting them
CREATE TABLE track_stats (
    track_id   bigint PRIMARY KEY,
    like_count bigint NOT NULL DEFAULT 0 CHECK (like_count >= 0)
);
