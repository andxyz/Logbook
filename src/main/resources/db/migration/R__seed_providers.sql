INSERT INTO providers (key, name)
VALUES ('manual', 'Manual'),
       ('toyota_dealership', 'Toyota Dealership'),
       ('mr_lube', 'Mr. Lube'),
       ('apple', 'Apple Store'),
       ('best_buy', 'Best Buy')
ON CONFLICT (key) DO NOTHING;
