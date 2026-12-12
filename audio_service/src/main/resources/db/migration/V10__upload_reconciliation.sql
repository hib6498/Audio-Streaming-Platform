-- Phase 7b: what the reconciler needs to know about an upload, and what a message needs to carry.

-- When the client said "done" (the job was queued then) and when the transcode result was taken in.
-- A completed upload with no settled_at is one whose answer has not been seen yet.
ALTER TABLE storage_status ADD COLUMN completed_at timestamp(6);
ALTER TABLE storage_status ADD COLUMN settled_at   timestamp(6);
-- How many times the job was sent again because no answer came.
ALTER TABLE storage_status ADD COLUMN redispatches integer NOT NULL DEFAULT 0;

-- Uploads completed before this migration: encoding ones get a fresh grace period, the rest are
-- already settled.
UPDATE storage_status SET completed_at = now() WHERE status = 'COMPLETED';
UPDATE storage_status s
   SET settled_at = now()
  FROM tracks t
 WHERE t.track_id = s.track_id
   AND s.status = 'COMPLETED'
   AND t.status <> 'ENCODING';

CREATE INDEX ix_storage_status_unsettled
    ON storage_status (completed_at)
 WHERE status = 'COMPLETED' AND settled_at IS NULL;
CREATE INDEX ix_storage_status_pending
    ON storage_status (expires_at)
 WHERE status = 'PENDING';

-- The id of the request that caused a message, sent along as an AMQP property.
ALTER TABLE outbox_message ADD COLUMN correlation_id varchar(100);
