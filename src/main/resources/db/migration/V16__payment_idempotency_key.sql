-- BR-25: an attempt to charge a fine is sent to the gateway with one idempotency key, stored before the call and
-- reused on a retry. The key is unique, so the same charge can never be recorded twice (SCRUM-61).
ALTER TABLE payments ADD CONSTRAINT uq_payments_idempotency_key UNIQUE (idempotency_key);
