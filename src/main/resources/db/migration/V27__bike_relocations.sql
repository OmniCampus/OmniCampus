-- Relocating bikes between terminals (SCRUM-74, BR-28). While in transit a bike has no dock and names the terminal it
-- is moved to; it keeps a dock there (BR-05) and is not offered until the operator confirms its arrival.
ALTER TABLE bikes ADD COLUMN relocating_to_terminal_id VARCHAR(64) REFERENCES terminals (id);

CREATE INDEX idx_bikes_relocating_to ON bikes (relocating_to_terminal_id) WHERE relocating_to_terminal_id IS NOT NULL;

-- The relocations of each bike: its history of moves, who started them and when they arrived.
CREATE TABLE bike_relocations (
    id VARCHAR(64) PRIMARY KEY,
    bike_id VARCHAR(64) NOT NULL REFERENCES bikes (id),
    from_terminal_id VARCHAR(64) REFERENCES terminals (id),
    to_terminal_id VARCHAR(64) NOT NULL REFERENCES terminals (id),
    started_by VARCHAR(64) NOT NULL REFERENCES app_users (id),
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    arrived_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT ck_relocations_arrival CHECK (arrived_at IS NULL OR arrived_at >= started_at),
    CONSTRAINT ck_relocations_target CHECK (from_terminal_id IS NULL OR from_terminal_id <> to_terminal_id)
);

-- A bike is in at most one relocation at a time.
CREATE UNIQUE INDEX uq_relocations_in_transit ON bike_relocations (bike_id) WHERE arrived_at IS NULL;
CREATE INDEX idx_relocations_bike ON bike_relocations (bike_id, started_at);
