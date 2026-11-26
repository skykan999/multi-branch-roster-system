SET @default_branch_id := (SELECT id FROM branch ORDER BY sort_order ASC, id ASC LIMIT 1);

UPDATE app_user SET role = 'ADMIN' WHERE role = 'MANAGER';

ALTER TABLE app_user
    ADD COLUMN branch_id BIGINT NULL AFTER role;
UPDATE app_user SET branch_id = @default_branch_id WHERE role = 'EMPLOYEE' AND branch_id IS NULL;

ALTER TABLE employee_invite
    ADD COLUMN branch_id BIGINT NULL AFTER employee_name,
    ADD COLUMN target_role VARCHAR(20) NOT NULL DEFAULT 'EMPLOYEE' AFTER branch_id;
UPDATE employee_invite SET branch_id = @default_branch_id WHERE branch_id IS NULL;
ALTER TABLE employee_invite MODIFY COLUMN branch_id BIGINT NOT NULL;

ALTER TABLE availability_day
    ADD COLUMN branch_id BIGINT NULL AFTER id;
UPDATE availability_day SET branch_id = @default_branch_id WHERE branch_id IS NULL;
ALTER TABLE availability_day MODIFY COLUMN branch_id BIGINT NOT NULL;
CREATE INDEX ix_avail_branch_date ON availability_day (branch_id, work_date);

ALTER TABLE shift_requirement
    ADD COLUMN branch_id BIGINT NULL AFTER id;
UPDATE shift_requirement SET branch_id = @default_branch_id WHERE branch_id IS NULL;
ALTER TABLE shift_requirement MODIFY COLUMN branch_id BIGINT NOT NULL;
CREATE INDEX ix_shift_req_branch_day ON shift_requirement (branch_id, day_type, job_role, sort_order);

ALTER TABLE submission_lock
    ADD COLUMN branch_id BIGINT NULL AFTER id;
UPDATE submission_lock SET branch_id = @default_branch_id WHERE branch_id IS NULL;
ALTER TABLE submission_lock MODIFY COLUMN branch_id BIGINT NOT NULL;
CREATE INDEX ix_lock_branch_period ON submission_lock (branch_id, period_from, period_to);

ALTER TABLE published_schedule
    ADD COLUMN branch_id BIGINT NULL AFTER id;
UPDATE published_schedule SET branch_id = @default_branch_id WHERE branch_id IS NULL;
ALTER TABLE published_schedule MODIFY COLUMN branch_id BIGINT NOT NULL;
ALTER TABLE published_schedule DROP INDEX uk_published_schedule_period;
ALTER TABLE published_schedule ADD CONSTRAINT uk_published_schedule_branch_period UNIQUE (branch_id, period_from, period_to);
