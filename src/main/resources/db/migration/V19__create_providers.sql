CREATE TABLE providers
(
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id  bigint      NOT NULL UNIQUE DEFAULT random_public_id(),
    key        text        NOT NULL UNIQUE CHECK (key ~ '^[a-z0-9]+(_[a-z0-9]+)*$'),
    name       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER providers_set_updated_at
    BEFORE UPDATE ON providers
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE providers IS 'A business or a person that writes txs, e.g. Mr. Lube. The code holds the trait set of each key';

COMMENT ON COLUMN providers.id IS 'Internal key for joins. Never shown in the API';
COMMENT ON COLUMN providers.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';
COMMENT ON COLUMN providers.key IS 'Stable name in the API and the code, e.g. mr_lube. Never changes';
COMMENT ON COLUMN providers.name IS 'Display name, e.g. Mr. Lube';
COMMENT ON COLUMN providers.created_at IS 'When the row was inserted';
COMMENT ON COLUMN providers.updated_at IS 'When the row last changed. Set by set_updated_at()';
