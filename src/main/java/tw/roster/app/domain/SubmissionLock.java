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
@Table(name = "submission_lock")
public class SubmissionLock {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId = 1L;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "deadline_at", nullable = false)
    private LocalDateTime deadlineAt;

    @Column(name = "note", length = 200)
    private String note;

    @Column(name = "updated_by", nullable = false, length = 80)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected SubmissionLock() {
    }

    public SubmissionLock(LocalDate periodFrom, LocalDate periodTo, LocalDateTime deadlineAt,
                          String note, String updatedBy, LocalDateTime updatedAt) {
        this(1L, periodFrom, periodTo, deadlineAt, note, updatedBy, updatedAt);
    }

    public SubmissionLock(Long branchId, LocalDate periodFrom, LocalDate periodTo, LocalDateTime deadlineAt,
                          String note, String updatedBy, LocalDateTime updatedAt) {
        this.branchId = branchId == null ? 1L : branchId;
        this.periodFrom = periodFrom;
        this.periodTo = periodTo;
        this.deadlineAt = deadlineAt;
        this.note = note;
        this.updatedBy = updatedBy;
        this.updatedAt = updatedAt;
    }

    public Long getId() { return id; }
    public Long getBranchId() { return branchId; }
    public LocalDate getPeriodFrom() { return periodFrom; }
    public LocalDate getPeriodTo() { return periodTo; }
    public LocalDateTime getDeadlineAt() { return deadlineAt; }
    public String getNote() { return note; }
    public String getUpdatedBy() { return updatedBy; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
