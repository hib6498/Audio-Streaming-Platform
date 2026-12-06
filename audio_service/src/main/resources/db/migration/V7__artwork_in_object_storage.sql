-- Artwork now lives in object storage (the assets bucket), not on the service's disk. The column
-- holds the storage key of the image instead of an absolute file path. Development data only:
-- the old files are not copied, so every track starts again with the default artwork.
UPDATE tracks SET cover_art = NULL, cover_art_content_type = NULL WHERE cover_art IS NOT NULL;
ALTER TABLE tracks RENAME COLUMN cover_art TO cover_art_key;
ALTER TABLE tracks RENAME CONSTRAINT ck_tracks_cover_art_type TO ck_tracks_cover_art_key_type;

-- v1 has no way to set playlist artwork, so the column was never used.
ALTER TABLE playlist DROP COLUMN cover_art;