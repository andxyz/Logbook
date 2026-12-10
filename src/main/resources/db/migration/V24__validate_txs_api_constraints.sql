ALTER TABLE txs VALIDATE CONSTRAINT txs_meta_check;

ALTER TABLE txs VALIDATE CONSTRAINT txs_external_id_check;

ALTER TABLE txs VALIDATE CONSTRAINT txs_deleted_by_user_id_fkey;
