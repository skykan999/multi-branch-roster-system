package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.ShiftChangeRequest;

import java.util.List;

public interface ShiftChangeRequestRepository extends JpaRepository<ShiftChangeRequest, Long> {
    List<ShiftChangeRequest> findAllByBranchIdOrderByCreatedAtDesc(Long branchId);

    List<ShiftChangeRequest> findAllByRequesterUsernameOrderByCreatedAtDesc(String requesterUsername);

    List<ShiftChangeRequest> findAllByStatus(String status);
}
