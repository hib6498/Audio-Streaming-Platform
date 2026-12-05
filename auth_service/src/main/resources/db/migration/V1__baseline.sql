-- auth_service schema, written fresh from the entities (dev-only, like audio_service's V1).
-- Entities declare @SequenceGenerator(allocationSize = 50), so INCREMENT BY must be 50.
CREATE SEQUENCE users_user_id_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE users (
    user_id      bigint       PRIMARY KEY,
    username     varchar(30)  NOT NULL,
    email        varchar(255) NOT NULL,
    display_name varchar(50)  NOT NULL,
    password     varchar(255) NOT NULL,
    created_at   timestamp(6) NOT NULL,
    updated_at   timestamp(6) NOT NULL,
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT uq_users_email UNIQUE (email),
    -- emails are stored lower-cased, so "Ada@x.com" and "ada@x.com" cannot both register
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email))
);

CREATE TABLE profile (
    user_id     bigint       PRIMARY KEY,
    description varchar(500),
    -- the name of the file inside STORAGE_LOCATION; null means the default avatar
    profile_pic varchar(255),
    updated_at  timestamp(6) NOT NULL,
    CONSTRAINT fk_profile_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
);

-- Only a SHA-256 hash of the refresh token is stored, so a copy of this table cannot be replayed.
CREATE TABLE refresh_tokens (
    token_hash varchar(64)  PRIMARY KEY,
    user_id    bigint       NOT NULL,
    expires_at timestamp(6) NOT NULL,
    revoked    boolean      NOT NULL DEFAULT false,
    created_at timestamp(6) NOT NULL,
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_expires ON refresh_tokens (expires_at);

CREATE TABLE service_credentials (
    client_id varchar(255) PRIMARY KEY,
    secret    varchar(255) NOT NULL
);
