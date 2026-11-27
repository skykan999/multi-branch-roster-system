package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false, unique = true, length = 80)
    private String username;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "roster_name", length = 100)
    private String rosterName;

    @Column(name = "password_hash", nullable = false, length = 120)
    private String passwordHash;

    @Column(name = "role", nullable = false, length = 20)
    private String role;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected AppUser() {
    }

    public AppUser(String username, String displayName, String passwordHash, String role, LocalDateTime createdAt) {
        this(username, displayName, passwordHash, role, null, createdAt);
    }

    public AppUser(String username, String displayName, String passwordHash, String role,
                   Long branchId, LocalDateTime createdAt) {
        this.username = username;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.role = role;
        this.branchId = branchId;
        this.active = true;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getDisplayName() { return displayName; }
    public String getRosterName() { return rosterName; }
    public String getEffectiveRosterName() {
        return (rosterName != null && !rosterName.isBlank()) ? rosterName.trim() : displayName;
    }
    public String getPasswordHash() { return passwordHash; }
    public String getRole() { return role; }
    public Long getBranchId() { return branchId; }
    public boolean isActive() { return active; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public void updateUsername(String username) {
        this.username = username;
    }

    public void updatePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void updateDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public void updateRosterName(String rosterName) {
        this.rosterName = (rosterName == null || rosterName.isBlank()) ? null : rosterName.trim();
    }

    public void updateRole(String role) {
        this.role = role;
    }

    public void updateBranchId(Long branchId) {
        this.branchId = branchId;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
