SET lock_timeout = '5s';

ALTER TABLE txs DROP COLUMN provided_by;

DROP TYPE tx_provided_by;
