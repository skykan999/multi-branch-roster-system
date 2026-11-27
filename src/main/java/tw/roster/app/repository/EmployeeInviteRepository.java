package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tw.roster.app.domain.EmployeeInvite;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EmployeeInviteRepository extends JpaRepository<EmployeeInvite, Long> {
    Optional<EmployeeInvite> findByInviteCode(String inviteCode);

    List<EmployeeInvite> findAllByOrderByCreatedAtDesc();

    List<EmployeeInvite> findAllByBranchIdOrderByCreatedAtDesc(Long branchId);

    @Modifying
    @Query("UPDATE EmployeeInvite e SET e.usedCount = e.usedCount + 1, e.usedAt = :now, e.usedByUsername = :username " +
           "WHERE e.id = :id AND e.revoked = false AND e.usedCount < e.maxUses")
    int claimInviteUse(@Param("id") Long id, @Param("username") String username, @Param("now") LocalDateTime now);
}
