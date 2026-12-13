-- Every change of an account's role or status, with who made it and when (SCRUM-69, BR-02). No foreign key to the
-- admin who made it: the record outlives any later change of that admin's own account.
CREATE TABLE account_changes (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    field VARCHAR(20) NOT NULL CHECK (field IN ('ROLE', 'ENABLED')),
    old_value VARCHAR(30) NOT NULL,
    new_value VARCHAR(30) NOT NULL,
    changed_by VARCHAR(64) NOT NULL,
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_account_changes_user ON account_changes (user_id, changed_at);
