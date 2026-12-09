INSERT INTO tags (user_id, is_global_tag, name)
VALUES (999, true, 'Car'),
       (999, true, 'Truck'),
       (999, true, 'Motorcycle'),
       (999, true, 'Boat'),
       (999, true, 'RV'),
       (999, true, 'House'),
       (999, true, 'Cottage')
ON CONFLICT (user_id, name) DO NOTHING;
