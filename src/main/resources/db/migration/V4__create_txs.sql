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

COMMENT ON COLUMN txs.id IS 'Internal key for joins. Never shown in the API';
COMMENT ON COLUMN txs.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';
COMMENT ON COLUMN txs.logbook_id IS 'Deleting the logbook deletes its txs';
COMMENT ON COLUMN txs.provided_by IS 'Who reported it, e.g. mr_lube. Limits which trait keys payload may hold';
COMMENT ON COLUMN txs.entry_type IS 'spend or fund';
COMMENT ON COLUMN txs.total_amount IS 'Whole amount, never negative, e.g. 129.9900. See docs/arch-decision-record/db-money.md';
COMMENT ON COLUMN txs.currency_code IS 'ISO 4217, e.g. CAD';
COMMENT ON COLUMN txs.payload IS 'Trait bag, e.g. {"odometer":{"km":85000},"oil_change":{"viscosity":"0W-20","filter_replaced":true}}';
COMMENT ON COLUMN txs.occurred_at IS 'When the work was done, e.g. a tire change logged a month later';
COMMENT ON COLUMN txs.created_at IS 'When the row was inserted';
COMMENT ON COLUMN txs.updated_at IS 'When the row last changed. Set by set_updated_at()';
