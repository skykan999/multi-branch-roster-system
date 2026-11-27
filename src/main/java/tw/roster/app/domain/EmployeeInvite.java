package tw.roster.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "employee_invite")
public class EmployeeInvite {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invite_code", nullable = false, unique = true, length = 64)
    private String inviteCode;

    @Column(name = "employee_name", nullable = false, length = 100)
    private String employeeName;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "target_role", nullable = false, length = 20)
    private String targetRole;

    @Column(name = "created_by", nullable = false, length = 80)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @Column(name = "used_by_username", length = 80)
    private String usedByUsername;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    @Column(name = "max_uses", nullable = false)
    private int maxUses = 1;

    @Column(name = "used_count", nullable = false)
    private int usedCount = 0;

    protected EmployeeInvite() {
    }

    public EmployeeInvite(String inviteCode, String employeeName, String createdBy,
                          LocalDateTime createdAt, LocalDateTime expiresAt) {
        this(inviteCode, employeeName, 1L, "EMPLOYEE", createdBy, createdAt, expiresAt);
    }

    public EmployeeInvite(String inviteCode, String employeeName, Long branchId, String targetRole,
                          String createdBy, LocalDateTime createdAt, LocalDateTime expiresAt) {
        this(inviteCode, employeeName, branchId, targetRole, createdBy, createdAt, expiresAt, 1);
    }

    public EmployeeInvite(String inviteCode, String employeeName, Long branchId, String targetRole,
                          String createdBy, LocalDateTime createdAt, LocalDateTime expiresAt, int maxUses) {
        this.inviteCode = inviteCode;
        this.employeeName = employeeName;
        this.branchId = branchId;
        this.targetRole = targetRole == null || targetRole.isBlank() ? "EMPLOYEE" : targetRole;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.revoked = false;
        this.maxUses = Math.max(1, maxUses);
        this.usedCount = 0;
    }

    public Long getId() { return id; }
    public String getInviteCode() { return inviteCode; }
    public String getEmployeeName() { return employeeName; }
    public Long getBranchId() { return branchId; }
    public String getTargetRole() { return targetRole; }
    public String getCreatedBy() { return createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public LocalDateTime getUsedAt() { return usedAt; }
    public String getUsedByUsername() { return usedByUsername; }
    public boolean isRevoked() { return revoked; }
    public int getMaxUses() { return maxUses <= 0 ? 1 : maxUses; }
    public int getUsedCount() { return Math.max(0, usedCount); }
    public boolean isShared() { return getMaxUses() > 1; }

    public void markUsed(String username, LocalDateTime now) {
        this.usedByUsername = username;
        this.usedAt = now;
        this.usedCount = this.usedCount + 1;
    }

    public void revoke() {
        this.revoked = true;
    }
}
