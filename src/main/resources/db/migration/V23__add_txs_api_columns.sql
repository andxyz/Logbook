SET lock_timeout = '5s';

ALTER TABLE txs ADD COLUMN title text;

ALTER TABLE txs ADD COLUMN body text;

ALTER TABLE txs ADD COLUMN meta jsonb NOT NULL DEFAULT '{}';

ALTER TABLE txs ADD COLUMN external_id text;

ALTER TABLE txs ADD COLUMN deleted_at timestamptz;

ALTER TABLE txs ADD COLUMN deleted_by_user_id bigint;

ALTER TABLE txs
    ADD CONSTRAINT txs_meta_check CHECK (jsonb_typeof(meta) = 'object') NOT VALID;

ALTER TABLE txs
    ADD CONSTRAINT txs_external_id_check CHECK (length(external_id) BETWEEN 1 AND 255) NOT VALID;

ALTER TABLE txs
    ADD CONSTRAINT txs_deleted_by_user_id_fkey FOREIGN KEY (deleted_by_user_id) REFERENCES users (id) ON DELETE SET NULL NOT VALID;

COMMENT ON COLUMN txs.title IS 'Short label, e.g. Oil change. 1 to 200 characters';
COMMENT ON COLUMN txs.body IS 'Free text, e.g. Rear wiper blade is worn. Up to 5,000 characters';
COMMENT ON COLUMN txs.meta IS 'The caller''s own flat strings, e.g. {"bay":"3"}. The API never reads it';
COMMENT ON COLUMN txs.external_id IS 'The provider''s own ID, e.g. ML-44812. Unique per logbook and origin provider';
COMMENT ON COLUMN txs.deleted_at IS 'When the owner deleted the tx. Null while it is live';
COMMENT ON COLUMN txs.deleted_by_user_id IS 'Who deleted the tx. Null when it is live or when that user is gone';
