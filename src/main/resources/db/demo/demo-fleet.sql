-- Demo data (profile "demo"): the terminals and bikes of the simulator's bundled fleet (simulator/src/main/resources/
-- fleet.json), with the same ids, so the simulator's telemetry is applied. Safe to run on every start.
INSERT INTO terminals (id, name, docks, latitude, longitude, active) VALUES
    ('library', 'Library', 8, 40.6310, -8.6592, TRUE),
    ('engineering', 'Engineering', 6, 40.6332, -8.6597, TRUE),
    ('rectory', 'Rectory', 6, 40.6312, -8.6573, TRUE),
    ('residences', 'Residences', 6, 40.6286, -8.6566, TRUE),
    ('sports-hall', 'Sports Hall', 4, 40.6294, -8.6552, TRUE)
ON CONFLICT DO NOTHING;

-- UVS-0001 to UVS-0020, AVAILABLE e-bikes for short use, placed at the terminals in turn as the simulator does.
INSERT INTO bikes (id, frame_number, type, bike_usage, state, terminal_id, latitude, longitude)
SELECT 'demo-' || lpad(n::text, 4, '0'), 'UVS-' || lpad(n::text, 4, '0'), 'E_BIKE', 'SHORT', 'AVAILABLE',
       t.id, t.latitude, t.longitude
FROM generate_series(1, 20) AS n
JOIN (VALUES (0, 'library'), (1, 'engineering'), (2, 'rectory'), (3, 'residences'), (4, 'sports-hall'))
    AS slot (position, terminal_id) ON slot.position = (n - 1) % 5
JOIN terminals t ON t.id = slot.terminal_id
ON CONFLICT DO NOTHING;
