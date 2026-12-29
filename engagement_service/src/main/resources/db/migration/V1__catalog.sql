-- What exists in audio_service, as far as this service has been told. Deleted rows stay, so that
-- a late or repeated message cannot bring them back.
CREATE TABLE catalog_item (
    type       varchar(16) NOT NULL,
    id         bigint      NOT NULL,
    deleted    boolean     NOT NULL DEFAULT false,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (type, id)
);
