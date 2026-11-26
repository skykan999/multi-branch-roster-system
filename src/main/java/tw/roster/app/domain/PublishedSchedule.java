package tw.roster.app.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "published_schedule")
public class PublishedSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId = 1L;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "updated_by", nullable = false, length = 80)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("workDate ASC, id ASC")
    private List<PublishedScheduleEntry> entries = new ArrayList<>();

    protected PublishedSchedule() {
    }

    public PublishedSchedule(LocalDate periodFrom, LocalDate periodTo, String status,
                             String updatedBy, LocalDateTime updatedAt) {
        this(1L, periodFrom, periodTo, status, updatedBy, updatedAt);
    }

    public PublishedSchedule(Long branchId, LocalDate periodFrom, LocalDate periodTo, String status,
                             String updatedBy, LocalDateTime updatedAt) {
        this.branchId = branchId == null ? 1L : branchId;
        this.periodFrom = periodFrom;
        this.periodTo = periodTo;
        this.status = status;
        this.updatedBy = updatedBy;
        this.updatedAt = updatedAt;
    }

    public Long getBranchId() { return branchId; }

    public void updateMeta(String status, String updatedBy, LocalDateTime updatedAt) {
        this.status = status;
        this.updatedBy = updatedBy;
        this.updatedAt = updatedAt;
    }

    public void replaceEntries(List<PublishedScheduleEntry> newEntries) {
        this.entries.clear();
        for (PublishedScheduleEntry entry : newEntries) {
            entry.attachTo(this);
            this.entries.add(entry);
        }
    }

    public Long getId() { return id; }
    public LocalDate getPeriodFrom() { return periodFrom; }
    public LocalDate getPeriodTo() { return periodTo; }
    public String getStatus() { return status; }
    public String getUpdatedBy() { return updatedBy; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public List<PublishedScheduleEntry> getEntries() { return entries; }
}
