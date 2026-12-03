CREATE TABLE users
(
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_url_slug text        NOT NULL UNIQUE,
    google_subject  text        NOT NULL UNIQUE,
    email           citext      NOT NULL UNIQUE,
    display_name    text        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER users_set_updated_at
    BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE users IS 'A person who signs in with Google, e.g. Sam';
