package tw.roster.app.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.AppUser;
import tw.roster.app.domain.EmployeeInvite;
import tw.roster.app.repository.AppUserRepository;
import tw.roster.app.repository.EmployeeInviteRepository;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class UserAccountService {
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();
    private final AppUserRepository userRepository;
    private final EmployeeInviteRepository inviteRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    public UserAccountService(AppUserRepository userRepository,
                              EmployeeInviteRepository inviteRepository,
                              PasswordEncoder passwordEncoder) {
        this(userRepository, inviteRepository, passwordEncoder, null);
    }

    @Autowired
    public UserAccountService(AppUserRepository userRepository,
                              EmployeeInviteRepository inviteRepository,
                              PasswordEncoder passwordEncoder,
                              JdbcTemplate jdbcTemplate) {
        this.userRepository = userRepository;
        this.inviteRepository = inviteRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void ensureBootstrapManager(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return;
        }
        String trimmed = username.trim();
        Optional<AppUser> existing = userRepository.findByUsernameIgnoreCase(trimmed);
        if (existing.isEmpty()) {
            Optional<AppUser> legacyManager = userRepository.findByUsernameIgnoreCase("manager");
            if (legacyManager.isPresent() && "ADMIN".equals(legacyManager.get().getRole())) {
                AppUser admin = legacyManager.get();
                admin.updateUsername(trimmed);
                admin.updatePassword(passwordEncoder.encode(rawPassword));
                userRepository.save(admin);
                return;
            }
            String displayName = userRepository.existsByDisplayName("總部管理員") ? "總部(" + trimmed + ")" : "總部管理員";
            userRepository.save(new AppUser(trimmed, displayName, passwordEncoder.encode(rawPassword),
                    "ADMIN", null, LocalDateTime.now()));
        }
    }

    @Transactional
    public UserSummary createUserDirect(String username, String displayName, String rawPassword,
                                        String role, Long branchId) {
        return createUserDirect(username, displayName, null, rawPassword, role, branchId);
    }

    @Transactional
    public UserSummary createUserDirect(String username, String displayName, String rosterName,
                                        String rawPassword, String role, Long branchId) {
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("請輸入顯示姓名");
        }
        String trimmedName = displayName.trim();
        if (trimmedName.length() > 100) {
            throw new IllegalArgumentException("姓名長度不可超過 100 字");
        }
        String trimmedRoster = (rosterName == null || rosterName.isBlank()) ? null : rosterName.trim();
        if (trimmedRoster != null && trimmedRoster.length() > 100) {
            throw new IllegalArgumentException("班表顯示名稱長度不可超過 100 字");
        }
        if (username == null || username.trim().length() < 3 || username.trim().length() > 80) {
            throw new IllegalArgumentException("帳號長度需為 3 到 80 個字元");
        }
        String normalizedUser = username.trim();
        if (!normalizedUser.matches("[A-Za-z0-9._@-]+")) {
            throw new IllegalArgumentException("帳號僅能包含英數字與 . _ @ -");
        }
        if (rawPassword == null || rawPassword.length() < 4) {
            throw new IllegalArgumentException("密碼至少需要 4 個字元");
        }
        if (userRepository.existsByUsernameIgnoreCase(normalizedUser)) {
            throw new IllegalArgumentException("此登入帳號已被使用：" + normalizedUser);
        }
        String normalizedRole = "ADMIN".equalsIgnoreCase(role) ? "ADMIN"
                : ("MANAGER".equalsIgnoreCase(role) ? "MANAGER" : "EMPLOYEE");
        Long effectiveBranch = "ADMIN".equals(normalizedRole) ? null : (branchId == null ? 1L : branchId);
        AppUser entity = new AppUser(
                normalizedUser, trimmedName, passwordEncoder.encode(rawPassword),
                normalizedRole, effectiveBranch, LocalDateTime.now());
        entity.updateRosterName(trimmedRoster);
        AppUser saved = userRepository.save(entity);
        return toUserSummary(saved);
    }

    @Transactional(readOnly = true)
    public Optional<AppUser> findByUsername(String username) {
        if (username == null || username.isBlank()) return Optional.empty();
        return userRepository.findByUsernameIgnoreCase(username.trim());
    }

    @Transactional(readOnly = true)
    public List<UserSummary> listUsers() {
        return userRepository.findAllByOrderByRoleDescDisplayNameAsc().stream()
                .map(this::toUserSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UserSummary> listUsersByBranch(Long branchId, boolean includeAdmins) {
        return userRepository.findAllByOrderByRoleDescDisplayNameAsc().stream()
                .filter(u -> (includeAdmins && "ADMIN".equals(u.getRole()))
                        || (branchId != null && branchId.equals(u.getBranchId())))
                .map(this::toUserSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> listActiveEmployeeNamesByBranch(Long branchId) {
        if (branchId == null) return List.of();
        return userRepository.findAllByOrderByRoleDescDisplayNameAsc().stream()
                .filter(u -> u.isActive() && "EMPLOYEE".equals(u.getRole()) && branchId.equals(u.getBranchId()))
                .map(AppUser::getEffectiveRosterName)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> listAssignableRosterNamesByBranch(Long branchId) {
        if (branchId == null) return List.of();
        return userRepository.findAllByOrderByRoleDescDisplayNameAsc().stream()
                .filter(u -> u.isActive() && (
                        branchId.equals(u.getBranchId())
                        || ("ADMIN".equals(u.getRole()) && u.getRosterName() != null && !u.getRosterName().isBlank())))
                .map(AppUser::getEffectiveRosterName)
                .distinct()
                .toList();
    }

    @Transactional
    public UserSummary updateUserRole(Long id, String targetRole, Long fallbackBranchId, String actingUsername) {
        if (targetRole == null || targetRole.isBlank()) {
            throw new IllegalArgumentException("請選擇目標角色");
        }
        String normalizedRole = switch (targetRole.trim().toUpperCase()) {
            case "ADMIN" -> "ADMIN";
            case "MANAGER" -> "MANAGER";
            case "EMPLOYEE" -> "EMPLOYEE";
            default -> throw new IllegalArgumentException("不支援的帳號角色：" + targetRole);
        };
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if (user.getUsername().equalsIgnoreCase(actingUsername)) {
            throw new IllegalArgumentException("不可修改目前登入中帳號的角色");
        }
        user.updateRole(normalizedRole);
        if ("ADMIN".equals(normalizedRole)) {
            user.updateBranchId(null);
        } else if (user.getBranchId() == null) {
            user.updateBranchId(fallbackBranchId != null ? fallbackBranchId : 1L);
        }
        return toUserSummary(userRepository.save(user));
    }

    @Transactional
    public UserSummary updateRosterName(Long id, String newRosterName) {
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        String trimmed = (newRosterName == null || newRosterName.isBlank()) ? null : newRosterName.trim();
        if (trimmed != null && trimmed.length() > 100) {
            throw new IllegalArgumentException("班表顯示名稱長度不可超過 100 字");
        }
        String oldEffective = user.getEffectiveRosterName();
        user.updateRosterName(trimmed);
        userRepository.saveAndFlush(user);
        String newEffective = user.getEffectiveRosterName();
        if (!oldEffective.equals(newEffective)) {
            syncEmployeeNameReferences(user.getBranchId(), oldEffective, newEffective);
        }
        return toUserSummary(user);
    }

    @Transactional
    public UserSummary transferUserBranch(Long id, Long targetBranchId) {
        if (targetBranchId == null) {
            throw new IllegalArgumentException("請選擇目標分店");
        }
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if ("ADMIN".equals(user.getRole())) {
            throw new IllegalArgumentException("總部管理員無須指定單一分店");
        }
        user.updateBranchId(targetBranchId);
        return toUserSummary(userRepository.save(user));
    }

    @Transactional
    public UserSummary setUserActive(Long id, boolean active, String actingUsername,
                                     Long actingBranchId, boolean isAdmin) {
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if (user.getUsername().equalsIgnoreCase(actingUsername)) {
            throw new IllegalArgumentException("不可停用目前正在使用的帳號");
        }
        if ("ADMIN".equals(user.getRole())) {
            throw new IllegalArgumentException("不可停用總部管理員帳號");
        }
        if (!isAdmin) {
            if ("MANAGER".equals(user.getRole())) {
                throw new IllegalArgumentException("只有總部管理員可以停用分店經理帳號");
            }
            if (actingBranchId == null || !actingBranchId.equals(user.getBranchId())) {
                throw new IllegalArgumentException("不可異動其他分店的員工帳號");
            }
        }
        user.setActive(active);
        return toUserSummary(userRepository.save(user));
    }

    private UserSummary toUserSummary(AppUser u) {
        return new UserSummary(u.getId(), u.getUsername(), u.getDisplayName(), u.getRosterName(),
                u.getRole(), u.getBranchId(), u.isActive(), u.getCreatedAt().toString());
    }

    @Transactional
    public InviteSummary createInvite(String employeeName, int validDays, String managerUsername) {
        return createInvite(employeeName, 1L, "EMPLOYEE", validDays, managerUsername, 1);
    }

    @Transactional
    public InviteSummary createInvite(String employeeName, Long branchId, String targetRole,
                                      int validDays, String managerUsername) {
        return createInvite(employeeName, branchId, targetRole, validDays, managerUsername, 1);
    }

    @Transactional
    public InviteSummary createInvite(String employeeName, Long branchId, String targetRole,
                                      int validDays, String managerUsername, int maxUses) {
        int clampedUses = maxUses <= 0 ? 1 : Math.min(maxUses, 500);
        if (employeeName == null || employeeName.isBlank()) {
            throw new IllegalArgumentException(clampedUses > 1 ? "請輸入共用邀請碼備註名稱" : "請輸入受邀人員姓名");
        }
        String trimmedName = employeeName.trim();
        String role = "MANAGER".equalsIgnoreCase(targetRole) ? "MANAGER" : "EMPLOYEE";
        Long effectiveBranch = branchId == null ? 1L : branchId;
        int days = validDays <= 0 ? 7 : Math.min(validDays, 30);
        String code = generateCode();
        LocalDateTime now = LocalDateTime.now();
        EmployeeInvite saved = inviteRepository.save(
                new EmployeeInvite(code, trimmedName, effectiveBranch, role, managerUsername, now, now.plusDays(days), clampedUses));
        return toInviteSummary(saved);
    }

    @Transactional(readOnly = true)
    public List<InviteSummary> listInvites() {
        return inviteRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toInviteSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InviteSummary> listInvitesByBranch(Long branchId) {
        return inviteRepository.findAllByBranchIdOrderByCreatedAtDesc(branchId).stream()
                .map(this::toInviteSummary)
                .toList();
    }

    @Transactional
    public void revokeInvite(Long id) {
        revokeInvite(id, null, true);
    }

    @Transactional
    public void revokeInvite(Long id, Long actingBranchId, boolean isAdmin) {
        EmployeeInvite invite = inviteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到邀請紀錄"));
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(invite.getBranchId()))) {
            throw new IllegalArgumentException("不可撤銷其他分店的邀請碼");
        }
        if (invite.getUsedAt() != null) {
            throw new IllegalArgumentException("此邀請碼已被使用，無法撤銷");
        }
        invite.revoke();
        inviteRepository.save(invite);
    }

    @Transactional
    public void deleteInvite(Long id) {
        deleteInvite(id, null, true);
    }

    @Transactional
    public void deleteInvite(Long id, Long actingBranchId, boolean isAdmin) {
        EmployeeInvite invite = inviteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到邀請紀錄"));
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(invite.getBranchId()))) {
            throw new IllegalArgumentException("不可刪除其他分店的邀請紀錄");
        }
        inviteRepository.delete(invite);
    }

    @Transactional
    public void deleteUser(Long id, String actingUsername) {
        deleteUser(id, actingUsername, null, true);
    }

    @Transactional
    public void deleteUser(Long id, String actingUsername, Long actingBranchId, boolean isAdmin) {
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if (user.getUsername().equalsIgnoreCase(actingUsername)) {
            throw new IllegalArgumentException("不可刪除目前正在使用的帳號");
        }
        if ("ADMIN".equals(user.getRole())) {
            throw new IllegalArgumentException("不可刪除總部管理員帳號");
        }
        if (!isAdmin) {
            if ("MANAGER".equals(user.getRole())) {
                throw new IllegalArgumentException("只有總部管理員可以刪除分店經理帳號");
            }
            if (actingBranchId == null || !actingBranchId.equals(user.getBranchId())) {
                throw new IllegalArgumentException("不可刪除其他分店的員工帳號");
            }
        }
        userRepository.delete(user);
    }

    @Transactional
    public UserSummary renameUser(Long id, String newDisplayName) {
        return renameUser(id, newDisplayName, null, true);
    }

    @Transactional
    public UserSummary renameUser(Long id, String newDisplayName, Long actingBranchId, boolean isAdmin) {
        if (newDisplayName == null || newDisplayName.isBlank()) {
            throw new IllegalArgumentException("員工姓名不可空白");
        }
        String trimmed = newDisplayName.trim();
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("員工姓名長度不可超過 100 字");
        }
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(user.getBranchId()))) {
            throw new IllegalArgumentException("不可修改其他分店人員的姓名");
        }
        String oldName = user.getDisplayName();
        if (oldName.equals(trimmed)) {
            return toUserSummary(user);
        }
        String oldEffective = user.getEffectiveRosterName();
        user.updateDisplayName(trimmed);
        userRepository.saveAndFlush(user);
        String newEffective = user.getEffectiveRosterName();
        if (!oldEffective.equals(newEffective)) {
            syncEmployeeNameReferences(user.getBranchId(), oldEffective, newEffective);
        }
        return toUserSummary(user);
    }

    private void syncEmployeeNameReferences(Long branchId, String oldName, String newName) {
        if (jdbcTemplate == null) return;
        if (branchId != null) {
            jdbcTemplate.update("UPDATE availability_day SET employee_name = ? WHERE branch_id = ? AND employee_name = ?", newName, branchId, oldName);
            jdbcTemplate.update("UPDATE employee_priority SET employee_name = ? WHERE employee_name = ?", newName, oldName);
            jdbcTemplate.update("UPDATE published_schedule_entry e JOIN published_schedule s ON e.schedule_id = s.id SET e.employee_name = ? WHERE s.branch_id = ? AND e.employee_name = ?", newName, branchId, oldName);
            jdbcTemplate.update("UPDATE employee_invite SET employee_name = ? WHERE branch_id = ? AND max_uses = 1 AND employee_name = ?", newName, branchId, oldName);
        } else {
            jdbcTemplate.update("UPDATE availability_day SET employee_name = ? WHERE employee_name = ?", newName, oldName);
            jdbcTemplate.update("UPDATE employee_priority SET employee_name = ? WHERE employee_name = ?", newName, oldName);
            jdbcTemplate.update("UPDATE published_schedule_entry SET employee_name = ? WHERE employee_name = ?", newName, oldName);
        }
    }

    @Transactional
    public void changeOwnPassword(String username, String currentPassword, String newPassword) {
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new IllegalArgumentException("請輸入目前密碼");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("新密碼至少需要 6 個字元");
        }
        AppUser user = userRepository.findByUsernameIgnoreCase(username.trim())
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("目前密碼不正確");
        }
        user.updatePassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    @Transactional
    public PasswordResetResult resetUserPassword(Long id, String actingUsername) {
        return resetUserPassword(id, actingUsername, null, true);
    }

    @Transactional
    public PasswordResetResult resetUserPassword(Long id, String actingUsername, Long actingBranchId, boolean isAdmin) {
        AppUser user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到使用者帳號"));
        if (user.getUsername().equalsIgnoreCase(actingUsername)) {
            throw new IllegalArgumentException("請使用「修改密碼」更改自己的密碼");
        }
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(user.getBranchId()) || !"EMPLOYEE".equals(user.getRole()))) {
            throw new IllegalArgumentException("只能重設自己分店員工的密碼");
        }
        String tempPassword = generateTempPassword();
        user.updatePassword(passwordEncoder.encode(tempPassword));
        userRepository.save(user);
        return new PasswordResetResult(user.getUsername(), user.getDisplayName(), tempPassword);
    }

    private String generateTempPassword() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    @Transactional(readOnly = true)
    public InvitePreview previewInvite(String inviteCode) {
        EmployeeInvite invite = validateInvite(inviteCode);
        int maxUses = invite.getMaxUses();
        int usedCount = invite.getUsedCount();
        int remaining = Math.max(0, maxUses - usedCount);
        return new InvitePreview(invite.getInviteCode(), invite.getEmployeeName(),
                invite.getExpiresAt().toString(), invite.isShared(), maxUses, usedCount, remaining);
    }

    @Transactional
    public AppUser registerWithInvite(String inviteCode, String username, String rawPassword) {
        return registerWithInvite(inviteCode, username, rawPassword, null);
    }

    @Transactional
    public AppUser registerWithInvite(String inviteCode, String username, String rawPassword, String customDisplayName) {
        EmployeeInvite invite = validateInvite(inviteCode);
        if (username == null || username.trim().length() < 3 || username.trim().length() > 80) {
            throw new IllegalArgumentException("帳號長度需為 3 到 80 個字元");
        }
        String normalizedUser = username.trim();
        if (!normalizedUser.matches("[A-Za-z0-9._@-]+")) {
            throw new IllegalArgumentException("帳號僅能包含英數字與 . _ @ -");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new IllegalArgumentException("密碼至少需要 6 個字元");
        }
        if (userRepository.existsByUsernameIgnoreCase(normalizedUser)) {
            throw new IllegalArgumentException("此登入帳號已被使用");
        }
        String resolvedDisplayName;
        if (invite.isShared()) {
            if (customDisplayName == null || customDisplayName.isBlank()) {
                throw new IllegalArgumentException("請輸入您的姓名");
            }
            resolvedDisplayName = customDisplayName.trim();
            if (resolvedDisplayName.length() > 100) {
                throw new IllegalArgumentException("姓名長度不可超過 100 字");
            }
        } else {
            resolvedDisplayName = invite.getEmployeeName();
        }
        LocalDateTime now = LocalDateTime.now();
        String role = invite.getTargetRole() == null || invite.getTargetRole().isBlank()
                ? "EMPLOYEE" : invite.getTargetRole();
        AppUser user = userRepository.save(new AppUser(
                normalizedUser, resolvedDisplayName, passwordEncoder.encode(rawPassword),
                role, invite.getBranchId(), now));
        invite.markUsed(normalizedUser, now);
        inviteRepository.save(invite);
        return user;
    }

    private EmployeeInvite validateInvite(String inviteCode) {
        if (inviteCode == null || inviteCode.isBlank()) {
            throw new IllegalArgumentException("請輸入邀請碼");
        }
        EmployeeInvite invite = inviteRepository.findByInviteCode(inviteCode.trim().toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException("邀請碼不存在"));
        if (invite.isRevoked()) {
            throw new IllegalArgumentException("此邀請碼已被撤銷");
        }
        if (invite.getUsedCount() >= invite.getMaxUses() || (!invite.isShared() && invite.getUsedAt() != null)) {
            throw new IllegalArgumentException(invite.isShared() ? "此共用邀請碼名額已滿" : "此邀請碼已被使用");
        }
        if (invite.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("此邀請碼已過期，請聯絡經理重新發送");
        }
        return invite;
    }

    private String generateCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == 4) sb.append('-');
            sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private InviteSummary toInviteSummary(EmployeeInvite invite) {
        boolean exhausted = invite.getUsedCount() >= invite.getMaxUses() || (!invite.isShared() && invite.getUsedAt() != null);
        String status = exhausted ? "USED"
                : invite.isRevoked() ? "REVOKED"
                : invite.getExpiresAt().isBefore(LocalDateTime.now()) ? "EXPIRED" : "ACTIVE";
        return new InviteSummary(
                invite.getId(), invite.getInviteCode(), invite.getEmployeeName(),
                invite.getBranchId(), invite.getTargetRole(),
                invite.getCreatedBy(), invite.getCreatedAt().toString(),
                invite.getExpiresAt().toString(),
                invite.getUsedAt() == null ? null : invite.getUsedAt().toString(),
                invite.getUsedByUsername(), status, invite.getMaxUses(), invite.getUsedCount());
    }

    public record UserSummary(Long id, String username, String displayName, String rosterName, String role, Long branchId,
                              boolean active, String createdAt) { }

    public record InviteSummary(Long id, String inviteCode, String employeeName, Long branchId, String targetRole,
                                String createdBy, String createdAt, String expiresAt, String usedAt,
                                String usedByUsername, String status, int maxUses, int usedCount) { }

    public record InvitePreview(String inviteCode, String employeeName, String expiresAt,
                                boolean shared, int maxUses, int usedCount, int remainingUses) { }

    public record PasswordResetResult(String username, String displayName, String temporaryPassword) { }
}
