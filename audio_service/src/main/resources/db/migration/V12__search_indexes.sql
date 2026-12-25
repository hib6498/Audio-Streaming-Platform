CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Trigram indexes serve substring and typo-tolerant matching.
CREATE INDEX ix_user_info_replica_display_name_trgm
    ON user_info_replica USING gin (lower(display_name) gin_trgm_ops);
CREATE INDEX ix_tracks_title_trgm ON tracks USING gin (lower(title) gin_trgm_ops);

-- A trigram index is of little use for very short input. text_pattern_ops lets LIKE 'ab%' use a
-- B-tree whatever the database collation is.
CREATE INDEX ix_user_info_replica_display_name_prefix
    ON user_info_replica (lower(display_name) text_pattern_ops);
CREATE INDEX ix_user_info_replica_username_prefix
    ON user_info_replica (lower(username) text_pattern_ops);
CREATE INDEX ix_tracks_title_prefix ON tracks (lower(title) text_pattern_ops);
