CREATE TABLE availability_day (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_name VARCHAR(100) NOT NULL,
    job_role VARCHAR(30) NOT NULL,
    work_date DATE NOT NULL,
    availability_status VARCHAR(20) NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_availability_employee_date UNIQUE (employee_name, work_date),
    INDEX ix_availability_work_date (work_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE availability_slot (
    id BIGINT NOT NULL AUTO_INCREMENT,
    day_id BIGINT NOT NULL,
    slot_order INT NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_slot_availability_day FOREIGN KEY (day_id)
        REFERENCES availability_day (id) ON DELETE CASCADE,
    CONSTRAINT uk_day_slot_order UNIQUE (day_id, slot_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
