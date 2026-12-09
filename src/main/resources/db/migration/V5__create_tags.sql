CREATE TABLE tags
(
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       citext      NOT NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER tags_set_updated_at
    BEFORE UPDATE ON tags
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE logbooks_tags
(
    logbook_id bigint      NOT NULL REFERENCES logbooks (id) ON DELETE CASCADE,
    tag_id     bigint      NOT NULL REFERENCES tags (id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (logbook_id, tag_id)
);

CREATE INDEX logbooks_tags_tag_id_idx ON logbooks_tags (tag_id);

CREATE TRIGGER logbooks_tags_set_updated_at
    BEFORE UPDATE ON logbooks_tags
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE tags IS 'A label that admins and automation put on logbooks for customer support, e.g. Car';

COMMENT ON COLUMN tags.id IS 'Internal key for joins. Never shown in the API';
COMMENT ON COLUMN tags.name IS 'Unique per owner, case-insensitive, e.g. Car';
COMMENT ON COLUMN tags.created_at IS 'When the row was inserted';
COMMENT ON COLUMN tags.updated_at IS 'When the row last changed. Set by set_updated_at()';

COMMENT ON TABLE logbooks_tags IS 'Which tags a logbook has. Many to many';

COMMENT ON COLUMN logbooks_tags.logbook_id IS 'Deleting the logbook removes its tags';
COMMENT ON COLUMN logbooks_tags.tag_id IS 'Deleting the tag removes it from every logbook';
COMMENT ON COLUMN logbooks_tags.created_at IS 'When the tag was added';
COMMENT ON COLUMN logbooks_tags.updated_at IS 'When the row last changed. Set by set_updated_at()';
