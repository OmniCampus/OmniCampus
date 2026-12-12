-- Damage fines (SCRUM-60, BR-22). The deposit of a closed plan is held until the operator inspects the returned bike,
-- so a damage is taken from it first; the inspection records when it was done and what is left to refund.
ALTER TABLE rental_plans
    ADD COLUMN inspected_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN deposit_refund NUMERIC(10, 2) CONSTRAINT ck_plans_deposit_refund CHECK (deposit_refund >= 0);

-- Plans closed before this rule already gave their deposit back: their return counts as inspected.
UPDATE rental_plans SET inspected_at = now(), deposit_refund = 0 WHERE status = 'CLOSED' AND deposit_status <> 'HELD';

-- A damage fine names the ride or the plan of the user who had the bike last.
ALTER TABLE fines ADD CONSTRAINT ck_fines_damage_link CHECK (type <> 'DAMAGE' OR ride_id IS NOT NULL OR plan_id IS NOT NULL);

CREATE INDEX idx_plans_bike_closed ON rental_plans (bike_id, created_at) WHERE status = 'CLOSED';
