SET lock_timeout = '5s';

ALTER TABLE txs ADD COLUMN provider_id bigint NOT NULL;

ALTER TABLE txs ADD COLUMN origin_provider_id bigint NOT NULL;

ALTER TABLE txs
    ADD CONSTRAINT txs_provider_id_fkey FOREIGN KEY (provider_id) REFERENCES providers (id) NOT VALID;

ALTER TABLE txs
    ADD CONSTRAINT txs_origin_provider_id_fkey FOREIGN KEY (origin_provider_id) REFERENCES providers (id) NOT VALID;

COMMENT ON COLUMN txs.provider_id IS 'Provider of the current version, e.g. manual. Limits the trait keys of payload';
COMMENT ON COLUMN txs.origin_provider_id IS 'Provider that wrote the tx first, e.g. mr_lube. Never changes';
