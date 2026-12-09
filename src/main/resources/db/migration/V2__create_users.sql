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

COMMENT ON COLUMN users.id IS 'Internal key for joins. Never shown in the API';
COMMENT ON COLUMN users.public_url_slug IS 'Account name in public URLs, e.g. sam-stevens. A random 16-char default until the user picks one';
COMMENT ON COLUMN users.google_subject IS 'Google OIDC sub claim, e.g. 110169484474386276334. Never changes';
COMMENT ON COLUMN users.email IS 'From the Google ID token, e.g. sam@example.com';
COMMENT ON COLUMN users.display_name IS 'From the Google ID token, e.g. Sam Stevens';
COMMENT ON COLUMN users.created_at IS 'When the row was inserted';
COMMENT ON COLUMN users.updated_at IS 'When the row last changed. Set by set_updated_at()';
