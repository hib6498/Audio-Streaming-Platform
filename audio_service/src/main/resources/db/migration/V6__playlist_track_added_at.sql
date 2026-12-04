-- A playlist keeps its tracks in the order they were added. Rows that already exist get the
-- migration time; their relative order was never recorded, so trackId breaks the tie.
ALTER TABLE playlist_track ADD COLUMN added_at timestamp(6) NOT NULL DEFAULT now();
ALTER TABLE playlist_track ALTER COLUMN added_at DROP DEFAULT;
