CREATE TABLE shift_requirement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    day_type VARCHAR(16) NOT NULL,
    shift_label VARCHAR(16) NOT NULL,
    job_role VARCHAR(30) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    alt_start_time TIME NULL,
    alt_end_time TIME NULL,
    headcount INT NOT NULL DEFAULT 1,
    required TINYINT(1) NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    INDEX ix_shift_req_day_role (day_type, job_role, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO shift_requirement (day_type, shift_label, job_role, start_time, end_time, alt_start_time, alt_end_time, headcount, required, sort_order) VALUES
('WEEKDAY', '早班', '內場', '11:00:00', '15:00:00', NULL, NULL, 2, 1, 1),
('WEEKDAY', '晚班', '內場', '17:00:00', '21:00:00', NULL, NULL, 1, 1, 2),
('WEEKDAY', '晚班', '內場', '17:30:00', '21:00:00', NULL, NULL, 1, 1, 3),
('WEEKDAY', '晚班', '內場', '18:00:00', '22:00:00', '18:00:00', '00:00:00', 1, 1, 4),
('WEEKDAY', '打烊', '內場', '20:00:00', '00:00:00', '21:00:00', '00:00:00', 1, 0, 5),

('WEEKDAY', '早班', '外場', '11:00:00', '15:00:00', NULL, NULL, 2, 1, 1),
('WEEKDAY', '晚班', '外場', '17:00:00', '21:00:00', NULL, NULL, 1, 1, 2),
('WEEKDAY', '晚班', '外場', '17:30:00', '21:00:00', NULL, NULL, 1, 1, 3),
('WEEKDAY', '晚班', '外場', '18:00:00', '22:00:00', '18:00:00', '00:00:00', 1, 1, 4),
('WEEKDAY', '打烊', '外場', '20:00:00', '00:00:00', '21:00:00', '00:00:00', 1, 0, 5),

('WEEKEND', '早班', '內場', '11:00:00', '15:00:00', NULL, NULL, 2, 1, 1),
('WEEKEND', '早班', '內場', '11:30:00', '15:00:00', NULL, NULL, 1, 1, 2),
('WEEKEND', '早班', '內場', '12:00:00', '16:00:00', NULL, NULL, 1, 1, 3),
('WEEKEND', '晚班', '內場', '16:00:00', '21:00:00', NULL, NULL, 1, 1, 4),
('WEEKEND', '晚班', '內場', '17:00:00', '21:00:00', NULL, NULL, 1, 1, 5),
('WEEKEND', '晚班', '內場', '17:30:00', '22:00:00', NULL, NULL, 1, 1, 6),
('WEEKEND', '晚班', '內場', '18:00:00', '00:00:00', '18:00:00', '22:00:00', 1, 1, 7),
('WEEKEND', '打烊', '內場', '20:00:00', '00:00:00', '21:00:00', '00:00:00', 1, 0, 8),

('WEEKEND', '早班', '外場', '11:00:00', '15:00:00', NULL, NULL, 2, 1, 1),
('WEEKEND', '早班', '外場', '11:30:00', '15:00:00', NULL, NULL, 1, 1, 2),
('WEEKEND', '早班', '外場', '12:00:00', '16:00:00', NULL, NULL, 1, 1, 3),
('WEEKEND', '晚班', '外場', '16:00:00', '21:00:00', NULL, NULL, 1, 1, 4),
('WEEKEND', '晚班', '外場', '17:00:00', '21:00:00', NULL, NULL, 1, 1, 5),
('WEEKEND', '晚班', '外場', '17:30:00', '22:00:00', NULL, NULL, 1, 1, 6),
('WEEKEND', '晚班', '外場', '18:00:00', '00:00:00', '18:00:00', '22:00:00', 1, 1, 7),
('WEEKEND', '打烊', '外場', '20:00:00', '00:00:00', '21:00:00', '00:00:00', 1, 0, 8);
