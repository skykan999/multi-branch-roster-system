package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "attendance_record")
public class AttendanceRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "username", nullable = false, length = 80)
    private String username;

    @Column(name = "employee_name", nullable = false, length = 100)
    private String employeeName;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "clock_in", nullable = false)
    private LocalDateTime clockIn;

    @Column(name = "clock_out")
    private LocalDateTime clockOut;

    @Column(name = "worked_minutes")
    private Integer workedMinutes;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "adjusted_by", length = 80)
    private String adjustedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected AttendanceRecord() {
    }

    public AttendanceRecord(Long branchId, String username, String employeeName,
                            LocalDate workDate, LocalDateTime clockIn, String note, LocalDateTime now) {
        this.branchId = branchId == null ? 1L : branchId;
        this.username = username;
        this.employeeName = employeeName;
        this.workDate = workDate;
        this.clockIn = clockIn;
        this.note = note;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public Long getBranchId() { return branchId; }
    public String getUsername() { return username; }
    public String getEmployeeName() { return employeeName; }
    public LocalDate getWorkDate() { return workDate; }
    public LocalDateTime getClockIn() { return clockIn; }
    public LocalDateTime getClockOut() { return clockOut; }
    public Integer getWorkedMinutes() { return workedMinutes; }
    public String getNote() { return note; }
    public String getAdjustedBy() { return adjustedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public void clockOut(LocalDateTime outTime, String extraNote) {
        if (outTime.isBefore(this.clockIn)) {
            throw new IllegalArgumentException("下班打卡時間不可早於上班打卡時間");
        }
        this.clockOut = outTime;
        this.workedMinutes = (int) ChronoUnit.MINUTES.between(this.clockIn, outTime);
        if (extraNote != null && !extraNote.isBlank()) {
            this.note = this.note == null || this.note.isBlank()
                    ? extraNote.trim()
                    : this.note + "；" + extraNote.trim();
        }
        this.updatedAt = outTime;
    }

    public void adjust(LocalDateTime newIn, LocalDateTime newOut, String newNote, String managerUsername, LocalDateTime now) {
        if (newIn == null) {
            throw new IllegalArgumentException("上班時間不可空白");
        }
        if (newOut != null && newOut.isBefore(newIn)) {
            throw new IllegalArgumentException("下班時間不可早於上班時間");
        }
        this.clockIn = newIn;
        this.workDate = newIn.toLocalDate();
        this.clockOut = newOut;
        this.workedMinutes = newOut == null ? null : (int) ChronoUnit.MINUTES.between(newIn, newOut);
        this.note = newNote == null || newNote.isBlank() ? null : newNote.trim();
        this.adjustedBy = managerUsername;
        this.updatedAt = now;
    }
}
