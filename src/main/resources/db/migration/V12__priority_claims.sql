-- Priority claims (SCRUM-67): BR-03, a claim counts only once the client manager verifies it, and BR-16, the
-- waiting-list tier derived from the user group and the verified claims.
ALTER TABLE app_users ADD COLUMN user_group VARCHAR(16) NOT NULL DEFAULT 'STUDENT'
    CONSTRAINT ck_app_users_group CHECK (user_group IN ('STUDENT', 'STAFF'));

CREATE TABLE priority_claims (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    criterion VARCHAR(32) NOT NULL
        CONSTRAINT ck_claims_criterion CHECK (criterion IN ('REDUCED_MOBILITY', 'SOCIAL_SUPPORT_GRANT', 'DISTANCE_OVER_3_KM')),
    status VARCHAR(16) NOT NULL
        CONSTRAINT ck_claims_status CHECK (status IN ('PENDING', 'VERIFIED', 'REJECTED')),
    declared_at TIMESTAMP WITH TIME ZONE NOT NULL,
    decided_at TIMESTAMP WITH TIME ZONE,
    decision_reason VARCHAR(255),
    decided_by VARCHAR(64) REFERENCES app_users (id),
    -- Optimistic locking: a second decision on a claim already decided fails instead of overwriting it.
    version BIGINT NOT NULL DEFAULT 0
);

-- One live claim per user and criterion; a rejection stays on record, so declaring the criterion again
-- inserts a new row and the history is kept. The service maps the violation to a 409.
CREATE UNIQUE INDEX uq_priority_claims_live ON priority_claims (user_id, criterion) WHERE status <> 'REJECTED';

CREATE INDEX idx_claims_status ON priority_claims (status, declared_at);
