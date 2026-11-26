package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalTime;

@Entity
@Table(name = "shift_requirement")
public class ShiftRequirement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId = 1L;

    @Column(name = "day_type", nullable = false, length = 16)
    private String dayType;

    @Column(name = "shift_label", nullable = false, length = 16)
    private String shiftLabel;

    @Column(name = "job_role", nullable = false, length = 30)
    private String jobRole;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "alt_start_time")
    private LocalTime altStartTime;

    @Column(name = "alt_end_time")
    private LocalTime altEndTime;

    @Column(name = "headcount", nullable = false)
    private int headcount;

    @Column(name = "required", nullable = false)
    private boolean required;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ShiftRequirement() {
    }

    public ShiftRequirement(String dayType, String shiftLabel, String jobRole,
                            LocalTime startTime, LocalTime endTime,
                            LocalTime altStartTime, LocalTime altEndTime,
                            int headcount, boolean required, int sortOrder) {
        this(1L, dayType, shiftLabel, jobRole, startTime, endTime, altStartTime, altEndTime, headcount, required, sortOrder);
    }

    public ShiftRequirement(Long branchId, String dayType, String shiftLabel, String jobRole,
                            LocalTime startTime, LocalTime endTime,
                            LocalTime altStartTime, LocalTime altEndTime,
                            int headcount, boolean required, int sortOrder) {
        this.branchId = branchId == null ? 1L : branchId;
        this.dayType = dayType;
        this.shiftLabel = shiftLabel;
        this.jobRole = jobRole;
        this.startTime = startTime;
        this.endTime = endTime;
        this.altStartTime = altStartTime;
        this.altEndTime = altEndTime;
        this.headcount = headcount;
        this.required = required;
        this.sortOrder = sortOrder;
    }

    public Long getId() { return id; }
    public Long getBranchId() { return branchId; }
    public String getDayType() { return dayType; }
    public String getShiftLabel() { return shiftLabel; }
    public String getJobRole() { return jobRole; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public LocalTime getAltStartTime() { return altStartTime; }
    public LocalTime getAltEndTime() { return altEndTime; }
    public int getHeadcount() { return headcount; }
    public boolean isRequired() { return required; }
    public int getSortOrder() { return sortOrder; }
}
