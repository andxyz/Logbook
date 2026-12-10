CREATE INDEX CONCURRENTLY txs_logbook_occurred_idx ON txs (logbook_id, occurred_at DESC, id DESC);
