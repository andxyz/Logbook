INSERT INTO users (id, public_url_slug, google_subject, email, display_name)
    OVERRIDING SYSTEM VALUE
VALUES (999, 'system', 'system:seed', 'system-seed@logbook.invalid', 'System Seed User');

SELECT setval(pg_get_serial_sequence('users', 'id'), GREATEST(1000, (SELECT max(id) FROM users) + 1), false);
