CREATE TABLE txs
(
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id     bigint         NOT NULL UNIQUE DEFAULT random_public_id(),
    logbook_id    bigint         NOT NULL REFERENCES logbooks (id) ON DELETE CASCADE,
    provided_by   tx_provided_by NOT NULL,
    entry_type    tx_entry_type  NOT NULL,
    total_amount  numeric(19, 4) NOT NULL CHECK (total_amount >= 0),
    currency_code char(3)        NOT NULL DEFAULT 'CAD' CHECK (currency_code ~ '^[A-Z]{3}$'),
    payload       jsonb          NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(payload) = 'object'),
    occurred_at   timestamptz    NOT NULL,
    created_at    timestamptz    NOT NULL DEFAULT now(),
    updated_at    timestamptz    NOT NULL DEFAULT now()
);

CREATE INDEX txs_logbook_id_occurred_at_idx ON txs (logbook_id, occurred_at DESC);
CREATE INDEX txs_payload_idx ON txs USING gin (payload);

CREATE TRIGGER txs_set_updated_at
    BEFORE UPDATE ON txs
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE txs IS 'One maintenance event or payment, e.g. a Mr. Lube oil change';
