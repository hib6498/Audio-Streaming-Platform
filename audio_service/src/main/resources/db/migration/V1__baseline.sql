-- Entities declare @SequenceGenerator(allocationSize = 50), so INCREMENT BY must be 50.
CREATE SEQUENCE tracks_track_id_seq      START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE storage_status_id_seq    START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE playlist_playlist_id_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE user_info_replica (
    user_id      bigint       PRIMARY KEY,
    username     varchar(255),
    display_name varchar(255) NOT NULL,
    profile_pic  varchar(255)
);

CREATE TABLE storage_status (
    id         bigint       PRIMARY KEY,
    s3_key     varchar(255) NOT NULL,
    expires_at timestamp(6) NOT NULL,
    status     varchar(20)  NOT NULL,
    CONSTRAINT ck_storage_status_status CHECK (status IN ('PENDING', 'FAILED', 'COMPLETED'))
);

CREATE TABLE tracks (
    track_id          bigint       PRIMARY KEY,
    title             varchar(255) NOT NULL,
    status            varchar(20)  NOT NULL,
    cover_art         varchar(255),
    created_at        timestamp(6) NOT NULL,
    storage_status_id bigint,
    CONSTRAINT uq_tracks_storage_status UNIQUE (storage_status_id),
    CONSTRAINT fk_tracks_storage_status FOREIGN KEY (storage_status_id) REFERENCES storage_status (id),
    CONSTRAINT ck_tracks_status CHECK (status IN ('DRAFT', 'ENCODING', 'READY'))
);

CREATE TABLE track_artists (
    track_id bigint      NOT NULL,
    user_id  bigint      NOT NULL,
    role     varchar(20) NOT NULL,
    PRIMARY KEY (track_id, user_id),
    CONSTRAINT fk_track_artists_track FOREIGN KEY (track_id) REFERENCES tracks (track_id),
    CONSTRAINT fk_track_artists_user  FOREIGN KEY (user_id)  REFERENCES user_info_replica (user_id),
    CONSTRAINT ck_track_artists_role CHECK (role IN ('OWNER', 'FEATURE'))
);
-- The primary key already serves "artists of a track"; this serves "tracks of an artist".
CREATE INDEX ix_track_artists_user ON track_artists (user_id);

CREATE TABLE playlist (
    playlist_id bigint       PRIMARY KEY,
    title       varchar(255) NOT NULL,
    created_at  timestamp(6) NOT NULL,
    user_id     bigint,
    description varchar(255),
    cover_art   varchar(255),
    CONSTRAINT fk_playlist_user FOREIGN KEY (user_id) REFERENCES user_info_replica (user_id)
);
CREATE INDEX ix_playlist_user ON playlist (user_id);

CREATE TABLE playlist_track (
    playlist_id bigint NOT NULL,
    track_id    bigint NOT NULL,
    PRIMARY KEY (playlist_id, track_id),
    CONSTRAINT fk_playlist_track_playlist FOREIGN KEY (playlist_id) REFERENCES playlist (playlist_id),
    CONSTRAINT fk_playlist_track_track    FOREIGN KEY (track_id)    REFERENCES tracks (track_id)
);
-- Deleting a track looks up every playlist entry that references it.
CREATE INDEX ix_playlist_track_track ON playlist_track (track_id);