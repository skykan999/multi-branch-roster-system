CREATE TABLE special_date (
    id BIGINT NOT NULL AUTO_INCREMENT,
    branch_id BIGINT NULL,
    special_date DATE NOT NULL,
    day_mode VARCHAR(20) NOT NULL,
    label VARCHAR(100) NOT NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_special_date_branch_date (branch_id, special_date),
    INDEX idx_special_date_date (special_date)
);
