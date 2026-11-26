CREATE TABLE app_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(80) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    password_hash VARCHAR(120) NOT NULL,
    role VARCHAR(20) NOT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_app_user_username UNIQUE (username),
    CONSTRAINT uk_app_user_display_name UNIQUE (display_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE employee_invite (
    id BIGINT NOT NULL AUTO_INCREMENT,
    invite_code VARCHAR(64) NOT NULL,
    employee_name VARCHAR(100) NOT NULL,
    created_by VARCHAR(80) NOT NULL,
    created_at DATETIME NOT NULL,
    expires_at DATETIME NOT NULL,
    used_at DATETIME NULL,
    used_by_username VARCHAR(80) NULL,
    revoked TINYINT(1) NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_employee_invite_code UNIQUE (invite_code),
    INDEX ix_employee_invite_name (employee_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE submission_lock (
    id BIGINT NOT NULL AUTO_INCREMENT,
    period_from DATE NOT NULL,
    period_to DATE NOT NULL,
    deadline_at DATETIME NOT NULL,
    note VARCHAR(200) NULL,
    updated_by VARCHAR(80) NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_submission_lock_period (period_from, period_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE published_schedule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    period_from DATE NOT NULL,
    period_to DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    updated_by VARCHAR(80) NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_published_schedule_period UNIQUE (period_from, period_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE published_schedule_entry (
    id BIGINT NOT NULL AUTO_INCREMENT,
    schedule_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    shift_label VARCHAR(16) NOT NULL,
    job_role VARCHAR(30) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    employee_name VARCHAR(100) NOT NULL,
    priority TINYINT(1) NOT NULL DEFAULT 0,
    required TINYINT(1) NOT NULL DEFAULT 1,
    assigned TINYINT(1) NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_pub_entry_schedule FOREIGN KEY (schedule_id)
        REFERENCES published_schedule (id) ON DELETE CASCADE,
    INDEX ix_pub_entry_date_emp (work_date, employee_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
