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

-- Free docks are now counted from the bikes docked at each terminal (SCRUM-71).
ALTER TABLE terminals DROP COLUMN bike_count;
