-- SCRUM-66 dropped the ROLE_ prefix from the remaining enum values; rows from before it would not map to the enum.
UPDATE app_users SET role = 'OPERATOR' WHERE role = 'ROLE_OPERATOR';
UPDATE app_users SET role = 'ADMIN' WHERE role = 'ROLE_ADMIN';
