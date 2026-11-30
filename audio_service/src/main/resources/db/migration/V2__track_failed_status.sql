ALTER TABLE tracks DROP CONSTRAINT ck_tracks_status;
ALTER TABLE tracks ADD CONSTRAINT ck_tracks_status
    CHECK (status IN ('DRAFT', 'ENCODING', 'READY', 'FAILED'));

ALTER TABLE tracks ADD COLUMN failure_reason varchar(1000);

-- Invariant: a reason exists only while the track is FAILED.
ALTER TABLE tracks ADD CONSTRAINT ck_tracks_failure_reason
    CHECK (failure_reason IS NULL OR status = 'FAILED');