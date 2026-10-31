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
import jakarta.persistence.UniqueConstraint;

import java.time.LocalTime;

@Entity
@Table(name = "availability_slot", uniqueConstraints = @UniqueConstraint(
        name = "uk_day_slot_order", columnNames = {"day_id", "slot_order"}))
public class AvailabilitySlot {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "day_id", nullable = false)
    private AvailabilityDay day;

    @Column(name = "slot_order", nullable = false)
    private int slotOrder;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    protected AvailabilitySlot() {
    }

    public AvailabilitySlot(int slotOrder, LocalTime startTime, LocalTime endTime) {
        this.slotOrder = slotOrder;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    void attachTo(AvailabilityDay day) {
        this.day = day;
    }

    void update(LocalTime startTime, LocalTime endTime) {
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public int getSlotOrder() { return slotOrder; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
}
