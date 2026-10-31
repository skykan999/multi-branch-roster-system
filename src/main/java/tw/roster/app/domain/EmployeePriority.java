package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "employee_priority")
public class EmployeePriority {
    @Id
    @Column(name = "employee_name", length = 100, nullable = false)
    private String employeeName;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected EmployeePriority() {
    }

    public EmployeePriority(String employeeName, LocalDateTime updatedAt) {
        this.employeeName = employeeName;
        this.updatedAt = updatedAt;
    }

    public String getEmployeeName() {
        return employeeName;
    }
}
