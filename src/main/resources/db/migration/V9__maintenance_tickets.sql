-- Maintenance tickets (SCRUM-76). A ticket's deadline comes from the SLA of its severity (BR-29).
CREATE TABLE maintenance_tickets (
    id VARCHAR(64) PRIMARY KEY,
    bike_id VARCHAR(64) NOT NULL REFERENCES bikes (id),
    severity VARCHAR(16) NOT NULL,
    description VARCHAR(500),
    status VARCHAR(16) NOT NULL,
    opened_at TIMESTAMP WITH TIME ZONE NOT NULL,
    deadline TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_tickets_deadline CHECK (deadline > opened_at)
);

CREATE INDEX idx_tickets_bike ON maintenance_tickets (bike_id);
CREATE INDEX idx_tickets_deadline ON maintenance_tickets (deadline);

-- The fleet keeps how many tickets of each bike are open, so the bike lifecycle (BR-26) does not read the tickets of
-- the maintenance module: a bike with an open ticket leaves service and cannot be activated.
ALTER TABLE bikes ADD COLUMN open_tickets INTEGER NOT NULL DEFAULT 0
    CONSTRAINT ck_bikes_open_tickets CHECK (open_tickets >= 0);
