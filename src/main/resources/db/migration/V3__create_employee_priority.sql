CREATE TABLE employee_priority (
    employee_name VARCHAR(100) NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (employee_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
