-- Messages to send to the broker, written in the same transaction as the change that caused them.
-- A relay sends them afterwards and marks them published; a message that was written is never lost,
-- and one that is sent twice is harmless to its (idempotent) consumer.
CREATE TABLE outbox_message (
    id              bigserial     PRIMARY KEY,
    exchange        varchar(100)  NOT NULL,
    routing_key     varchar(100)  NOT NULL,
    payload         varchar(8000) NOT NULL,
    created_at      timestamp(6)  NOT NULL,
    next_attempt_at timestamp(6)  NOT NULL,
    attempts        integer       NOT NULL DEFAULT 0,
    last_error      varchar(1000),
    published_at    timestamp(6)
);

-- The relay only ever asks for unpublished rows that are due.
CREATE INDEX ix_outbox_message_due ON outbox_message (next_attempt_at, id) WHERE published_at IS NULL;
