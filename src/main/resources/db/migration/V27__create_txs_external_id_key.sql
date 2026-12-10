CREATE UNIQUE INDEX CONCURRENTLY txs_logbook_external_id_origin_provider_key ON txs (logbook_id, external_id, origin_provider_id);
