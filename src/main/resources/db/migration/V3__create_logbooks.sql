CREATE TABLE logbooks
(
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id  bigint      NOT NULL UNIQUE DEFAULT random_public_id(),
    user_id    bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX logbooks_user_id_idx ON logbooks (user_id);

CREATE TRIGGER logbooks_set_updated_at
    BEFORE UPDATE ON logbooks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE logbooks IS 'One per maintained thing, e.g. Toyota Sienna';
