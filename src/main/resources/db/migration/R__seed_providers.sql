INSERT INTO providers (key, name)
VALUES ('manual', 'Manual'),
       ('toyota_dealership', 'Toyota Dealership'),
       ('mr_lube', 'Mr. Lube')
ON CONFLICT (key) DO NOTHING;
