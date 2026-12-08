-- Phase 3: the catalog (tracks) no longer knows about uploads. The link between the two tables is
-- turned around: an upload session points at its track, and the track records on its own where
-- its playable audio is.

-- Where the playable file is. Until now it lived in the upload row's s3_key, which was overwritten
-- when the transcode finished.
ALTER TABLE tracks ADD COLUMN stream_key varchar(255);
UPDATE tracks t
   SET stream_key = s.s3_key
  FROM storage_status s
 WHERE t.storage_status_id = s.id
   AND t.status = 'READY';

-- The upload session points at its track.
ALTER TABLE storage_status ADD COLUMN track_id bigint;
UPDATE storage_status s
   SET track_id = t.track_id
  FROM tracks t
 WHERE t.storage_status_id = s.id;
-- A session whose track no longer exists is leftover.
DELETE FROM storage_status WHERE track_id IS NULL;
ALTER TABLE storage_status ALTER COLUMN track_id SET NOT NULL;
ALTER TABLE storage_status ADD CONSTRAINT uq_storage_status_track UNIQUE (track_id);
ALTER TABLE storage_status ADD CONSTRAINT fk_storage_status_track
    FOREIGN KEY (track_id) REFERENCES tracks (track_id);

-- And the track no longer points at the session.
ALTER TABLE tracks DROP CONSTRAINT fk_tracks_storage_status;
ALTER TABLE tracks DROP CONSTRAINT uq_tracks_storage_status;
ALTER TABLE tracks DROP COLUMN storage_status_id;
