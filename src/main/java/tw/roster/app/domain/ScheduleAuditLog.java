package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "schedule_audit_log")
public class ScheduleAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "actor_username", nullable = false, length = 80)
    private String actorUsername;

    @Column(name = "action", nullable = false, length = 40)
    private String action;

    @Column(name = "summary", nullable = false, length = 500)
    private String summary;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ScheduleAuditLog() {
    }

    public ScheduleAuditLog(Long branchId, LocalDate periodFrom, LocalDate periodTo,
                            String actorUsername, String action, String summary, LocalDateTime createdAt) {
        this.branchId = branchId;
        this.periodFrom = periodFrom;
        this.periodTo = periodTo;
        this.actorUsername = actorUsername;
        this.action = action;
        this.summary = summary;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getBranchId() { return branchId; }
    public LocalDate getPeriodFrom() { return periodFrom; }
    public LocalDate getPeriodTo() { return periodTo; }
    public String getActorUsername() { return actorUsername; }
    public String getAction() { return action; }
    public String getSummary() { return summary; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
