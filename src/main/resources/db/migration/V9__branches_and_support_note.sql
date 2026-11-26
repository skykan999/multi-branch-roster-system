ALTER TABLE published_schedule_entry
    ADD COLUMN support_branch VARCHAR(40) NULL AFTER employee_name;

CREATE TABLE branch (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(40) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_branch_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO branch (name, sort_order) VALUES
('民生', 1),
('中和', 2),
('分店3', 3),
('分店4', 4),
('分店5', 5),
('分店6', 6),
('分店7', 7);
