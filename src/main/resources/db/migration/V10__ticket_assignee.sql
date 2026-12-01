-- Assigning maintenance tickets to technicians (SCRUM-77, BR-31); a technician's work list is ordered by deadline.
ALTER TABLE maintenance_tickets
    ADD COLUMN assigned_technician_id VARCHAR(64) REFERENCES app_users (id),
    ADD CONSTRAINT ck_tickets_assignee CHECK (status = 'OPEN' OR assigned_technician_id IS NOT NULL);

CREATE INDEX idx_tickets_technician ON maintenance_tickets (assigned_technician_id, deadline);
