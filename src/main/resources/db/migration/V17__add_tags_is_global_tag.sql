SET lock_timeout = '5s';

ALTER TABLE tags ADD COLUMN is_global_tag boolean NOT NULL DEFAULT false;

ALTER TABLE tags
    ADD CONSTRAINT tags_is_global_tag_check CHECK (is_global_tag = (user_id = 999)) NOT VALID;

COMMENT ON TABLE tags IS 'A label that a user puts on their own logbooks, e.g. Boat trailer. The System Seed User (999) owns the global tags';

COMMENT ON COLUMN tags.is_global_tag IS 'Every user can see and use the tag. True exactly when user_id is 999';
