-- Problems reported by end users (SCRUM-75, BR-29). A report is a ticket with its reporter and category, so the user
-- follows the status of the ticket. Only a safety report takes the bike out of service; the others are triaged by the
-- operator with the bike in service, and closing them must not put the bike back into service: holds_bike says which.
ALTER TABLE maintenance_tickets
    ADD COLUMN reporter_id VARCHAR(64) REFERENCES app_users (id),
    ADD COLUMN category VARCHAR(20),
    ADD COLUMN holds_bike BOOLEAN NOT NULL DEFAULT TRUE,
    ADD CONSTRAINT ck_tickets_report CHECK ((reporter_id IS NULL) = (category IS NULL)),
    ADD CONSTRAINT ck_tickets_category CHECK (category IN ('BRAKES', 'TYRE', 'BATTERY', 'LOCK', 'LIGHTS', 'OTHER'));

CREATE INDEX idx_tickets_reporter ON maintenance_tickets (reporter_id, opened_at);

-- The same problem of a bike is reported once while its ticket is open, as for faults (uq_tickets_open_fault, V23).
CREATE UNIQUE INDEX uq_tickets_open_report ON maintenance_tickets (bike_id, category)
    WHERE category IS NOT NULL AND status <> 'CLOSED';
