CREATE TABLE bikes (
    id VARCHAR(64) PRIMARY KEY,
    frame_number VARCHAR(64) NOT NULL,
    type VARCHAR(32) NOT NULL,
    bike_usage VARCHAR(16) NOT NULL,
    state VARCHAR(16) NOT NULL,
    terminal_id VARCHAR(64) REFERENCES terminals (id),
    version BIGINT NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_bikes_frame_number ON bikes (upper(frame_number));
CREATE INDEX idx_bikes_terminal ON bikes (terminal_id);

-- Free docks are now counted from the bikes docked at each terminal (SCRUM-71), so the provisional
-- bike_count of V2 goes. A count cannot be turned into bikes, so refuse to drop one that holds data:
-- such a terminal would show every dock free and could be deactivated (BR-27).
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM terminals WHERE bike_count > 0) THEN
        RAISE EXCEPTION 'terminals.bike_count holds data; register those bikes before migrating to V3';
    END IF;
END $$;

ALTER TABLE terminals DROP CONSTRAINT ck_terminals_bike_count;
ALTER TABLE terminals DROP COLUMN bike_count;
