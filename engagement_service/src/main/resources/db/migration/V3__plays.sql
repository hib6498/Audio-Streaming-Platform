-- one row per reported play; the client's id makes a retried report harmless
CREATE TABLE play_event (
    play_id   uuid        PRIMARY KEY,
    track_id  bigint      NOT NULL,
    user_id   bigint,
    played_at timestamptz NOT NULL DEFAULT now(),
    counted   boolean     NOT NULL DEFAULT false
);

-- only the rows still waiting to be added to a total
CREATE INDEX ix_play_event_uncounted ON play_event (played_at) WHERE NOT counted;
CREATE INDEX ix_play_event_played_at ON play_event (played_at);
CREATE INDEX ix_play_event_track ON play_event (track_id);

-- kept apart from play_event so that history survives the removal of old events
CREATE TABLE recently_played (
    user_id   bigint      NOT NULL,
    track_id  bigint      NOT NULL,
    played_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, track_id)
);

CREATE INDEX ix_recently_played_user ON recently_played (user_id, played_at DESC, track_id DESC);
CREATE INDEX ix_recently_played_track ON recently_played (track_id);

ALTER TABLE track_stats ADD COLUMN play_count bigint NOT NULL DEFAULT 0;
