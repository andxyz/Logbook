SET lock_timeout = '5s';

CREATE TABLE api_tokens
(
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id   bigint      NOT NULL UNIQUE DEFAULT random_public_id(),
    user_id     bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name        text        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 100),
    token_hash  text        NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    token_last4 text        NOT NULL CHECK (token_last4 ~ '^[0-9a-f]{4}$'),
    expires_at  timestamptz NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX api_tokens_user_created_idx ON api_tokens (user_id, created_at DESC, id DESC);

CREATE TRIGGER api_tokens_set_updated_at
    BEFORE UPDATE ON api_tokens
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE api_tokens IS 'A bearer token that a script sends in place of the session cookie. Stores the hash, never the token';

COMMENT ON COLUMN api_tokens.id IS 'Internal key for joins. Never shown in the API';
COMMENT ON COLUMN api_tokens.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';
COMMENT ON COLUMN api_tokens.user_id IS 'Owner. The token acts as this user';
COMMENT ON COLUMN api_tokens.name IS 'Picked by the user, 1 to 100 characters, e.g. Home script';
COMMENT ON COLUMN api_tokens.token_hash IS 'SHA-256 of the token as 64 hex characters. The token itself is never stored';
COMMENT ON COLUMN api_tokens.token_last4 IS 'Last 4 characters of the token, so a user can match a leaked token to its row';
COMMENT ON COLUMN api_tokens.expires_at IS 'The token fails from this time on. Picked by the caller, at most 365 days';
COMMENT ON COLUMN api_tokens.created_at IS 'When the row was inserted';
COMMENT ON COLUMN api_tokens.updated_at IS 'When the row last changed. Set by set_updated_at()';
