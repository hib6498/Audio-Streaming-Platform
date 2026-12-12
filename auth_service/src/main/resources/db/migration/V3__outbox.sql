-- Messages to send to the broker, written in the same transaction as the change that caused them
-- (a new user). A relay sends them afterwards and marks them published: a user that was committed
-- is never left without its event, and an event that is sent twice is harmless to audio_service,
-- which saves the same user again.
CREATE TABLE outbox_message (
    id              bigserial     PRIMARY KEY,
    exchange        varchar(100)  NOT NULL,
    routing_key     varchar(100)  NOT NULL,
    payload         varchar(8000) NOT NULL,
    created_at      timestamp(6)  NOT NULL,
    next_attempt_at timestamp(6)  NOT NULL,
    attempts        integer       NOT NULL DEFAULT 0,
    last_error      varchar(1000),
    published_at    timestamp(6),
    -- the id of the request that caused the message, sent along as an AMQP property
    correlation_id  varchar(100)
);

CREATE INDEX ix_outbox_message_due ON outbox_message (next_attempt_at, id) WHERE published_at IS NULL;
