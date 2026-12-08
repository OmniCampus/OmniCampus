-- SCRUM-56: an offer is valid for 48 hours (BR-18). The offer lives on the waiting-list request that received it
-- (SCRUM-55), so the deadline is one more column on that row, and the request can also end as ACTIVE, EXPIRED or
-- WITHDRAWN once the offer is answered.
-- Renumber on merge: V10 to V17 are claimed by branches in flight.
ALTER TABLE waiting_list_requests
    ADD COLUMN offer_expires_at TIMESTAMP WITH TIME ZONE,
    DROP CONSTRAINT ck_waiting_status,
    ADD CONSTRAINT ck_waiting_status CHECK (status IN ('WAITING', 'OFFERED', 'ACTIVE', 'EXPIRED', 'WITHDRAWN')),
    ADD CONSTRAINT ck_waiting_offer_expiry CHECK ((status = 'OFFERED') = (offer_expires_at IS NOT NULL));

-- The offers a sweep has to end (BR-18).
CREATE INDEX idx_waiting_expiry ON waiting_list_requests (offer_expires_at) WHERE status = 'OFFERED';
