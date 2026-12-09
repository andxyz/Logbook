SET lock_timeout = '5s';

ALTER TABLE tags ADD COLUMN public_id bigint NOT NULL DEFAULT random_public_id();

COMMENT ON COLUMN tags.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';
