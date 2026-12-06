-- Avatars now live in object storage (the assets bucket), not on the service's disk. profile_pic
-- holds the storage key of the image (avatars/users/<id>/<version>.<ext>) instead of a bare file
-- name. Development data only: the old files are not copied, so every user starts again with the
-- default avatar.
UPDATE profile SET profile_pic = NULL WHERE profile_pic IS NOT NULL;
