-- The client declares type and size when it asks for the upload URL; both are signed into the URL
-- and kept so the stored object can be compared against them later.
-- The defaults only backfill rows created before this migration, and are dropped right after so
-- every new row has to state both values.
ALTER TABLE storage_status
    ADD COLUMN content_type varchar(100) NOT NULL DEFAULT 'application/octet-stream',
    ADD COLUMN size_bytes   bigint       NOT NULL DEFAULT 0;

ALTER TABLE storage_status
    ALTER COLUMN content_type DROP DEFAULT,
    ALTER COLUMN size_bytes   DROP DEFAULT;

-- Nothing ever set FAILED on an upload (a failed transcode is a track status), and EXPIRED is
-- derived from expires_at, so an upload is stored as PENDING or COMPLETED only.
ALTER TABLE storage_status DROP CONSTRAINT ck_storage_status_status;
ALTER TABLE storage_status ADD CONSTRAINT ck_storage_status_status
    CHECK (status IN ('PENDING', 'COMPLETED'));