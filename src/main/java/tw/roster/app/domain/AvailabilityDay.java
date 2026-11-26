package tw.roster.app.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "availability_day", uniqueConstraints = @UniqueConstraint(
        name = "uk_availability_employee_date", columnNames = {"employee_name", "work_date"}))
public class AvailabilityDay {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId = 1L;

    @Column(name = "employee_name", nullable = false, length = 100)
    private String employeeName;

    @Column(name = "job_role", nullable = false, length = 30)
    private String jobRole;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability_status", nullable = false, length = 20)
    private AvailabilityStatus status;

    @Column(name = "early_unavailable", nullable = false)
    private boolean earlyUnavailable;

    @Column(name = "evening_unavailable", nullable = false)
    private boolean eveningUnavailable;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "day", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("slotOrder ASC")
    private List<AvailabilitySlot> slots = new ArrayList<>();

    protected AvailabilityDay() {
    }

    public AvailabilityDay(String employeeName, String jobRole, LocalDate workDate,
                           AvailabilityStatus status, boolean earlyUnavailable,
                           boolean eveningUnavailable, LocalDateTime updatedAt) {
        this(1L, employeeName, jobRole, workDate, status, earlyUnavailable, eveningUnavailable, updatedAt);
    }

    public AvailabilityDay(Long branchId, String employeeName, String jobRole, LocalDate workDate,
                           AvailabilityStatus status, boolean earlyUnavailable,
                           boolean eveningUnavailable, LocalDateTime updatedAt) {
        this.branchId = branchId == null ? 1L : branchId;
        this.employeeName = employeeName;
        this.jobRole = jobRole;
        this.workDate = workDate;
        this.status = status;
        this.earlyUnavailable = earlyUnavailable;
        this.eveningUnavailable = eveningUnavailable;
        this.updatedAt = updatedAt;
    }

    public void setBranchId(Long branchId) {
        if (branchId != null) this.branchId = branchId;
    }

    public Long getBranchId() { return branchId; }

    public void update(String jobRole, AvailabilityStatus status, boolean earlyUnavailable,
                       boolean eveningUnavailable, LocalDateTime updatedAt) {
        this.jobRole = jobRole;
        this.status = status;
        this.earlyUnavailable = status == AvailabilityStatus.AVAILABLE && earlyUnavailable;
        this.eveningUnavailable = status == AvailabilityStatus.AVAILABLE && eveningUnavailable;
        this.updatedAt = updatedAt;
    }

    public void replaceSlots(List<AvailabilitySlot> replacementSlots) {
        int sharedCount = Math.min(slots.size(), replacementSlots.size());
        for (int i = 0; i < sharedCount; i++) {
            AvailabilitySlot existing = slots.get(i);
            AvailabilitySlot replacement = replacementSlots.get(i);
            existing.update(replacement.getStartTime(), replacement.getEndTime());
        }
        while (slots.size() > replacementSlots.size()) {
            slots.remove(slots.size() - 1);
        }
        for (int i = sharedCount; i < replacementSlots.size(); i++) {
            AvailabilitySlot slot = replacementSlots.get(i);
            slot.attachTo(this);
            slots.add(slot);
        }
    }

    public Long getId() { return id; }
    public String getEmployeeName() { return employeeName; }
    public String getJobRole() { return jobRole; }
    public LocalDate getWorkDate() { return workDate; }
    public AvailabilityStatus getStatus() { return status; }
    public boolean isEarlyUnavailable() { return earlyUnavailable; }
    public boolean isEveningUnavailable() { return eveningUnavailable; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public List<AvailabilitySlot> getSlots() { return slots; }
}
