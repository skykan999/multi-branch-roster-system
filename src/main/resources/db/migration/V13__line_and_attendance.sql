ALTER TABLE branch ADD COLUMN line_target_id VARCHAR(100) NULL;

CREATE TABLE app_setting (
    setting_key VARCHAR(80) NOT NULL,
    setting_value VARCHAR(500) NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (setting_key)
);

CREATE TABLE attendance_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    branch_id BIGINT NOT NULL,
    username VARCHAR(80) NOT NULL,
    employee_name VARCHAR(100) NOT NULL,
    work_date DATE NOT NULL,
    clock_in DATETIME NOT NULL,
    clock_out DATETIME NULL,
    worked_minutes INT NULL,
    note VARCHAR(255) NULL,
    adjusted_by VARCHAR(80) NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_att_branch_date (branch_id, work_date),
    INDEX idx_att_user_date (username, work_date)
);
