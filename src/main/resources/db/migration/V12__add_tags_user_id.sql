SET lock_timeout = '5s';

ALTER TABLE tags ADD COLUMN user_id bigint NOT NULL;

COMMENT ON COLUMN tags.user_id IS 'Owner. Deleting the user deletes the tag. 999 is the System Seed User, who owns the global tags';
