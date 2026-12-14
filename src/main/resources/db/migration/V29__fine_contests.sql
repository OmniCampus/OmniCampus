-- Contesting a fine (SCRUM-63, BR-24). A fine is contested at most once, so the contest lives in the fine's own row:
-- why the user contests it, and the client manager's decision with the reply the user reads.
ALTER TABLE fines
    ADD COLUMN contest_status VARCHAR(16)
        CONSTRAINT ck_fines_contest_status CHECK (contest_status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    ADD COLUMN contest_reason VARCHAR(255),
    ADD COLUMN contested_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN contest_reply VARCHAR(255),
    ADD COLUMN contest_decided_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN contest_decided_by VARCHAR(64) REFERENCES app_users (id),
    ADD CONSTRAINT ck_fines_contest CHECK ((contest_status IS NOT NULL) = (contest_reason IS NOT NULL)
        AND (contest_status IS NOT NULL) = (contested_at IS NOT NULL)),
    ADD CONSTRAINT ck_fines_contest_decision CHECK (
        (contest_status IS NOT NULL AND contest_status <> 'PENDING') = (contest_reply IS NOT NULL)
        AND (contest_reply IS NOT NULL) = (contest_decided_at IS NOT NULL)
        AND (contest_reply IS NOT NULL) = (contest_decided_by IS NOT NULL));

-- The client manager's queue, the oldest first.
CREATE INDEX idx_fines_contest_pending ON fines (contested_at) WHERE contest_status = 'PENDING';

-- BR-25: a paid fine whose contest is accepted is refunded once, beside the one charge that paid it.
DROP INDEX uq_payments_fine_authorised;
CREATE UNIQUE INDEX uq_payments_fine_charge ON payments (fine_id) WHERE kind = 'CHARGE' AND status = 'AUTHORISED';
CREATE UNIQUE INDEX uq_payments_fine_refund ON payments (fine_id) WHERE kind = 'REFUND' AND status = 'AUTHORISED';
