CREATE TABLE schedule_audit_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    branch_id BIGINT NOT NULL,
    period_from DATE NOT NULL,
    period_to DATE NOT NULL,
    actor_username VARCHAR(80) NOT NULL,
    action VARCHAR(40) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_audit_branch_created (branch_id, created_at)
);

CREATE TABLE shift_change_request (
    id BIGINT NOT NULL AUTO_INCREMENT,
    branch_id BIGINT NOT NULL,
    requester_username VARCHAR(80) NOT NULL,
    requester_name VARCHAR(100) NOT NULL,
    shift_date DATE NOT NULL,
    shift_label VARCHAR(20) NOT NULL,
    job_role VARCHAR(20) NOT NULL,
    request_type VARCHAR(20) NOT NULL,
    target_employee_name VARCHAR(100) NULL,
    reason VARCHAR(300) NOT NULL,
    status VARCHAR(20) NOT NULL,
    reviewer_username VARCHAR(80) NULL,
    review_note VARCHAR(300) NULL,
    created_at DATETIME NOT NULL,
    reviewed_at DATETIME NULL,
    PRIMARY KEY (id),
    INDEX idx_req_branch_status (branch_id, status, created_at),
    INDEX idx_req_requester (requester_username, created_at)
);
