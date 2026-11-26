package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "branch")
public class Branch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true, length = 40)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "line_target_id", length = 100)
    private String lineTargetId;

    protected Branch() {
    }

    public Branch(String name, int sortOrder) {
        this.name = name;
        this.sortOrder = sortOrder;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public int getSortOrder() { return sortOrder; }
    public String getLineTargetId() { return lineTargetId; }

    public void rename(String name) {
        this.name = name;
    }

    public void updateLineTargetId(String lineTargetId) {
        this.lineTargetId = lineTargetId == null || lineTargetId.isBlank() ? null : lineTargetId.trim();
    }
}
