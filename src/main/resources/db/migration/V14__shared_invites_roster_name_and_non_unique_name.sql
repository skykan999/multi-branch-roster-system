ALTER TABLE app_user
    DROP INDEX uk_app_user_display_name,
    ADD COLUMN roster_name VARCHAR(100) NULL AFTER display_name,
    ADD INDEX ix_app_user_display_name (display_name);

ALTER TABLE employee_invite
    ADD COLUMN max_uses INT NOT NULL DEFAULT 1 AFTER revoked,
    ADD COLUMN used_count INT NOT NULL DEFAULT 0 AFTER max_uses;

UPDATE employee_invite
SET used_count = 1
WHERE used_at IS NOT NULL AND used_count = 0;
