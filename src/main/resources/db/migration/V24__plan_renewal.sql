-- SCRUM-53, BR-15: a plan renewed in its last 7 days pays the price of its next period. A renewal is a payment of its
-- own kind: the CHARGE of the plan is authorised once (uq_payments_plan_charge), and a plan may be renewed more than
-- once. Each renewal attempt keeps its idempotency key, also on a retry, so it is never charged twice (BR-25).
ALTER TABLE payments DROP CONSTRAINT ck_payments_kind;
ALTER TABLE payments ADD CONSTRAINT ck_payments_kind CHECK (kind IN ('CHARGE', 'REFUND', 'RENEWAL'));
