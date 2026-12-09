-- SCRUM-52, BR-14: a plan becomes active only after its price and a refundable deposit (default 50.00 EUR) are paid.
-- The deposit is held with the plan and returned when the plan is closed.
ALTER TABLE rental_plans ADD COLUMN deposit_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00
    CONSTRAINT ck_plans_deposit_amount CHECK (deposit_amount >= 0);
ALTER TABLE rental_plans ADD COLUMN deposit_status VARCHAR(16)
    CONSTRAINT ck_plans_deposit_status CHECK (deposit_status IN ('HELD', 'REFUNDED'));

-- A plan awaiting payment already holds its bike and the user's place in the list, as an active plan does (BR-12);
-- the old indexes on ACTIVE alone are replaced by these on the two holding states.
DROP INDEX uq_plans_active_user;
DROP INDEX uq_plans_active_bike;
CREATE UNIQUE INDEX uq_plans_holding_user ON rental_plans (user_id)
    WHERE status IN ('PENDING_PAYMENT', 'ACTIVE');
CREATE UNIQUE INDEX uq_plans_holding_bike ON rental_plans (bike_id)
    WHERE status IN ('PENDING_PAYMENT', 'ACTIVE');

-- BR-25: a payment charges a fine or a plan, and a refund returns a plan's deposit. Every attempt keeps its
-- idempotency key, also on a retry, so a charge or a refund is never made twice.
ALTER TABLE payments ALTER COLUMN fine_id DROP NOT NULL;
ALTER TABLE payments ADD COLUMN plan_id VARCHAR(64) REFERENCES rental_plans (id);
ALTER TABLE payments ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'CHARGE'
    CONSTRAINT ck_payments_kind CHECK (kind IN ('CHARGE', 'REFUND'));
ALTER TABLE payments ADD CONSTRAINT ck_payments_target CHECK ((fine_id IS NULL) <> (plan_id IS NULL));
CREATE UNIQUE INDEX uq_payments_plan_charge ON payments (plan_id) WHERE kind = 'CHARGE' AND status = 'AUTHORISED';
CREATE UNIQUE INDEX uq_payments_plan_refund ON payments (plan_id) WHERE kind = 'REFUND' AND status = 'AUTHORISED';
CREATE INDEX idx_payments_plan ON payments (plan_id, kind, created_at);

-- BR-14: an unpaid plan holds its bike only until the payment deadline, as an offer does (US-12: "the bike stays
-- reserved for me until my offer or subscription expires"); the daily sweep expires it and frees the bike.
ALTER TABLE rental_plans ADD COLUMN payment_expires_at TIMESTAMP WITH TIME ZONE;
CREATE INDEX idx_plans_pending_expiry ON rental_plans (payment_expires_at) WHERE status = 'PENDING_PAYMENT';

-- BR-20: a deposit fully taken by fines is not refunded, so it is forfeited rather than returned.
ALTER TABLE rental_plans DROP CONSTRAINT ck_plans_deposit_status;
ALTER TABLE rental_plans ADD CONSTRAINT ck_plans_deposit_status
    CHECK (deposit_status IN ('HELD', 'REFUNDED', 'FORFEITED'));
