-- The rules of use (SCRUM-84, BR-33). A rule the client manager changed is stored once; the defaults stay in
-- configuration. Every change is recorded with the old value, the new one, the author and the time.
CREATE TABLE rule_overrides (
    rule_key VARCHAR(64) PRIMARY KEY,
    value VARCHAR(255) NOT NULL
);

-- No foreign key to rule_overrides: the audit trail keeps every change, also after an override is removed.
CREATE TABLE rule_changes (
    id VARCHAR(64) PRIMARY KEY,
    rule_key VARCHAR(64) NOT NULL,
    old_value VARCHAR(255) NOT NULL,
    new_value VARCHAR(255) NOT NULL,
    changed_by VARCHAR(255) NOT NULL,
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_rule_changes_at ON rule_changes (changed_at DESC);
