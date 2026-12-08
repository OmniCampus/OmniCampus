-- Closing maintenance tickets (SCRUM-78, BR-31): what the technician did and when, from which the time to repair of
-- the KPIs (SCRUM-83) is taken. A ticket is closed exactly when it has both.
ALTER TABLE maintenance_tickets
    ADD COLUMN resolution VARCHAR(500),
    ADD COLUMN closed_at TIMESTAMP WITH TIME ZONE,
    ADD CONSTRAINT ck_tickets_closed CHECK ((status = 'CLOSED') = (resolution IS NOT NULL AND closed_at IS NOT NULL)),
    ADD CONSTRAINT ck_tickets_closed_after_opened CHECK (closed_at IS NULL OR closed_at >= opened_at);
