-- Tickets opened by a fault the fleet reported (SCRUM-82, BR-29). The code is kept, and the ticket of the operator
-- has none. Repeated faults with the same code must not open a second ticket while the first is open, so the database
-- holds one ticket per bike and code among the open ones: the check in the service is not enough under concurrency.
ALTER TABLE maintenance_tickets ADD COLUMN fault_code VARCHAR(50);

CREATE UNIQUE INDEX uq_tickets_open_fault ON maintenance_tickets (bike_id, fault_code)
    WHERE fault_code IS NOT NULL AND status <> 'CLOSED';
