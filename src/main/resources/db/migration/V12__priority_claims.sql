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
    -- Each criterion is declared once per user; the service maps the violation to a 409.
    CONSTRAINT uq_priority_claims_user_criterion UNIQUE (user_id, criterion)
);

CREATE INDEX idx_claims_status ON priority_claims (status, declared_at);
