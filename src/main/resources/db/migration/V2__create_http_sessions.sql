CREATE TABLE http_sessions (
    id         VARCHAR(128) PRIMARY KEY,
    value      TEXT      NOT NULL,
    expires_at TIMESTAMP NOT NULL
);
CREATE INDEX http_sessions_expires_at_idx ON http_sessions (expires_at);
