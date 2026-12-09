-- BR-20 (SCRUM-58): a late plan return is fined per day from the refundable deposit, and after 30 days the deposit is
-- forfeited and the plan is flagged NOT_RETURNED. One late-return fine per plan; the daily job keeps its amount up to
-- date as the days go by.
ALTER TABLE fines ADD COLUMN plan_id VARCHAR(64) REFERENCES rental_plans (id);

CREATE UNIQUE INDEX uq_fines_late_return_plan ON fines (plan_id) WHERE type = 'LATE_RETURN';
ALTER TABLE fines ADD CONSTRAINT ck_fines_late_return_plan CHECK (type <> 'LATE_RETURN' OR plan_id IS NOT NULL);

-- The plans the daily job looks at: still out after their last day.
CREATE INDEX idx_plans_due ON rental_plans (end_date) WHERE status IN ('ACTIVE', 'NOT_RETURNED');
