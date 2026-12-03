-- Artwork used to be served as JPEG whatever was uploaded. The real type is now stored with it.
ALTER TABLE tracks ADD COLUMN cover_art_content_type varchar(100);

-- Existing artwork was always labelled JPEG, so that is the type it keeps.
UPDATE tracks SET cover_art_content_type = 'image/jpeg' WHERE cover_art IS NOT NULL;

ALTER TABLE tracks ADD CONSTRAINT ck_tracks_cover_art_type
    CHECK ((cover_art IS NULL) = (cover_art_content_type IS NULL));