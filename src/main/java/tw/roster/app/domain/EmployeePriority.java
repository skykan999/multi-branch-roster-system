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

    @Column(name = "priority_role", length = 10)
    private String priorityRole;

    @Column(name = "priority_rank")
    private Integer priorityRank;

    protected EmployeePriority() {
    }

    public EmployeePriority(String employeeName, LocalDateTime updatedAt) {
        this(employeeName, updatedAt, null);
    }

    public EmployeePriority(String employeeName, LocalDateTime updatedAt, String priorityRole) {
        this(employeeName, updatedAt, priorityRole, null);
    }

    public EmployeePriority(String employeeName, LocalDateTime updatedAt, String priorityRole, Integer priorityRank) {
        this.employeeName = employeeName;
        this.updatedAt = updatedAt;
        this.priorityRole = priorityRole;
        this.priorityRank = priorityRank;
    }

    public String getEmployeeName() {
        return employeeName;
    }

    public String getPriorityRole() {
        return priorityRole;
    }

    public Integer getPriorityRank() {
        return priorityRank;
    }

    public void updatePriorityRole(String priorityRole, LocalDateTime updatedAt) {
        this.priorityRole = priorityRole;
        this.updatedAt = updatedAt;
    }

    public void updatePriority(String priorityRole, Integer priorityRank, LocalDateTime updatedAt) {
        this.priorityRole = priorityRole;
        this.priorityRank = priorityRank;
        this.updatedAt = updatedAt;
    }
}
