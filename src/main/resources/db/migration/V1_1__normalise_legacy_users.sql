-- Rows written before SCRUM-64: the enum value ROLE_USER became END_USER, and emails are now compared in lower case.
UPDATE app_users SET role = 'END_USER' WHERE role = 'ROLE_USER';

-- Fails on two accounts that differ only by case; those need a manual merge, not a silent pick.
UPDATE app_users SET email = lower(email) WHERE email <> lower(email);

-- With every email in lower case, the existing unique constraint also rejects case-only duplicates.
ALTER TABLE app_users ADD CONSTRAINT app_users_email_lowercase CHECK (email = lower(email));
