-- The waiting list ordered by priority (SCRUM-55). Each request keeps the rank of its applicant's tier when it was
-- made (BR-16), and the list is ordered by tier, then by time of request (BR-17). Requests made before this migration
-- had no tier and are treated as tier 3, the tier of a student without verified claims.
ALTER TABLE waiting_list_requests
    ADD COLUMN priority_tier INTEGER NOT NULL DEFAULT 3 CONSTRAINT ck_waiting_tier CHECK (priority_tier BETWEEN 1 AND 4),
    ADD COLUMN offered_bike_id VARCHAR(64) REFERENCES bikes (id),
    ADD CONSTRAINT ck_waiting_status CHECK (status IN ('WAITING', 'OFFERED')),
    ADD CONSTRAINT ck_waiting_offer CHECK ((status = 'OFFERED') = (offered_bike_id IS NOT NULL));

ALTER TABLE waiting_list_requests ALTER COLUMN priority_tier DROP DEFAULT;

-- A bike is offered to one request at a time.
CREATE UNIQUE INDEX uq_waiting_offered_bike ON waiting_list_requests (offered_bike_id) WHERE status = 'OFFERED';

-- The order in which requests are served (BR-17).
DROP INDEX idx_waiting_bike_type;
CREATE INDEX idx_waiting_order ON waiting_list_requests (bike_type, priority_tier, requested_at, id) WHERE status = 'WAITING';
