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
@Table(name = "shift_change_request")
public class ShiftChangeRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "requester_username", nullable = false, length = 80)
    private String requesterUsername;

    @Column(name = "requester_name", nullable = false, length = 100)
    private String requesterName;

    @Column(name = "shift_date", nullable = false)
    private LocalDate shiftDate;

    @Column(name = "shift_label", nullable = false, length = 20)
    private String shiftLabel;

    @Column(name = "job_role", nullable = false, length = 20)
    private String jobRole;

    @Column(name = "request_type", nullable = false, length = 20)
    private String requestType;

    @Column(name = "target_employee_name", length = 100)
    private String targetEmployeeName;

    @Column(name = "reason", nullable = false, length = 300)
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "reviewer_username", length = 80)
    private String reviewerUsername;

    @Column(name = "review_note", length = 300)
    private String reviewNote;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    protected ShiftChangeRequest() {
    }

    public ShiftChangeRequest(Long branchId, String requesterUsername, String requesterName,
                              LocalDate shiftDate, String shiftLabel, String jobRole,
                              String requestType, String targetEmployeeName, String reason,
                              LocalDateTime createdAt) {
        this.branchId = branchId;
        this.requesterUsername = requesterUsername;
        this.requesterName = requesterName;
        this.shiftDate = shiftDate;
        this.shiftLabel = shiftLabel;
        this.jobRole = jobRole;
        this.requestType = requestType;
        this.targetEmployeeName = targetEmployeeName;
        this.reason = reason;
        this.status = "PENDING";
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getBranchId() { return branchId; }
    public String getRequesterUsername() { return requesterUsername; }
    public String getRequesterName() { return requesterName; }
    public LocalDate getShiftDate() { return shiftDate; }
    public String getShiftLabel() { return shiftLabel; }
    public String getJobRole() { return jobRole; }
    public String getRequestType() { return requestType; }
    public String getTargetEmployeeName() { return targetEmployeeName; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public String getReviewerUsername() { return reviewerUsername; }
    public String getReviewNote() { return reviewNote; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }

    public void review(String status, String reviewerUsername, String reviewNote, LocalDateTime reviewedAt) {
        this.status = status;
        this.reviewerUsername = reviewerUsername;
        this.reviewNote = reviewNote;
        this.reviewedAt = reviewedAt;
    }
}
