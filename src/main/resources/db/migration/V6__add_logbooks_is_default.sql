ALTER TABLE logbooks
    ADD COLUMN is_default boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN logbooks.is_default IS 'The logbook that the dashboard opens. At most one per user';
