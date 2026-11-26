package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.EmployeeInvite;

import java.util.List;
import java.util.Optional;

public interface EmployeeInviteRepository extends JpaRepository<EmployeeInvite, Long> {
    Optional<EmployeeInvite> findByInviteCode(String inviteCode);

    List<EmployeeInvite> findAllByOrderByCreatedAtDesc();

    List<EmployeeInvite> findAllByBranchIdOrderByCreatedAtDesc(Long branchId);
}
