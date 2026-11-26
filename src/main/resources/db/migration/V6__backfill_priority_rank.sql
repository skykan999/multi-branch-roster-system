SET @priority_rank := 0;
UPDATE employee_priority
SET priority_rank = (@priority_rank := @priority_rank + 1)
WHERE priority_rank IS NULL
ORDER BY updated_at, employee_name;
