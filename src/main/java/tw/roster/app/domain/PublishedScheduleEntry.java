package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "published_schedule_entry")
public class PublishedScheduleEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private PublishedSchedule schedule;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "shift_label", nullable = false, length = 16)
    private String shiftLabel;

    @Column(name = "job_role", nullable = false, length = 30)
    private String jobRole;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "employee_name", nullable = false, length = 100)
    private String employeeName;

    @Column(name = "support_branch", length = 40)
    private String supportBranch;

    @Column(name = "priority", nullable = false)
    private boolean priority;

    @Column(name = "required", nullable = false)
    private boolean required;

    @Column(name = "assigned", nullable = false)
    private boolean assigned;

    protected PublishedScheduleEntry() {
    }

    public PublishedScheduleEntry(LocalDate workDate, String shiftLabel, String jobRole,
                                  LocalTime startTime, LocalTime endTime, String employeeName,
                                  String supportBranch, boolean priority, boolean required, boolean assigned) {
        this.workDate = workDate;
        this.shiftLabel = shiftLabel;
        this.jobRole = jobRole;
        this.startTime = startTime;
        this.endTime = endTime;
        this.employeeName = employeeName == null ? "" : employeeName;
        this.supportBranch = supportBranch == null || supportBranch.isBlank() ? null : supportBranch.trim();
        this.priority = priority;
        this.required = required;
        this.assigned = assigned;
    }

    public void attachTo(PublishedSchedule schedule) {
        this.schedule = schedule;
    }

    public Long getId() { return id; }
    public LocalDate getWorkDate() { return workDate; }
    public String getShiftLabel() { return shiftLabel; }
    public String getJobRole() { return jobRole; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public String getEmployeeName() { return employeeName; }
    public String getSupportBranch() { return supportBranch; }
    public boolean isPriority() { return priority; }
    public boolean isRequired() { return required; }
    public boolean isAssigned() { return assigned; }

    public void reassign(String employeeName, boolean assigned) {
        this.employeeName = employeeName == null ? "" : employeeName.trim();
        this.assigned = assigned && !this.employeeName.isBlank();
        if (!this.assigned) {
            this.supportBranch = null;
        }
    }
}
