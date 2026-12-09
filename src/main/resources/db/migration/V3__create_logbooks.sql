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

COMMENT ON COLUMN logbooks.id IS 'Internal key for joins. Never shown in the API';
COMMENT ON COLUMN logbooks.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';
COMMENT ON COLUMN logbooks.user_id IS 'Owner. Deleting the user deletes the logbook';
COMMENT ON COLUMN logbooks.name IS 'e.g. Toyota Sienna';
COMMENT ON COLUMN logbooks.created_at IS 'When the row was inserted';
COMMENT ON COLUMN logbooks.updated_at IS 'When the row last changed. Set by set_updated_at()';
