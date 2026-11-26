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
@Table(name = "special_date")
public class SpecialDate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "special_date", nullable = false)
    private LocalDate specialDate;

    @Column(name = "day_mode", nullable = false, length = 20)
    private String dayMode;

    @Column(name = "label", nullable = false, length = 100)
    private String label;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected SpecialDate() {
    }

    public SpecialDate(Long branchId, LocalDate specialDate, String dayMode, String label, LocalDateTime createdAt) {
        this.branchId = branchId;
        this.specialDate = specialDate;
        this.dayMode = dayMode;
        this.label = label;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getBranchId() { return branchId; }
    public LocalDate getSpecialDate() { return specialDate; }
    public String getDayMode() { return dayMode; }
    public String getLabel() { return label; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public void update(String dayMode, String label) {
        this.dayMode = dayMode;
        this.label = label;
    }
}
