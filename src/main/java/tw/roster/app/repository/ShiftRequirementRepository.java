package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.ShiftRequirement;

import java.util.List;

public interface ShiftRequirementRepository extends JpaRepository<ShiftRequirement, Long> {
    List<ShiftRequirement> findAllByOrderByDayTypeAscJobRoleAscSortOrderAscIdAsc();

    List<ShiftRequirement> findAllByDayTypeOrderByJobRoleAscSortOrderAscIdAsc(String dayType);

    List<ShiftRequirement> findAllByBranchIdOrderByDayTypeAscJobRoleAscSortOrderAscIdAsc(Long branchId);

    List<ShiftRequirement> findAllByBranchIdAndDayTypeOrderByJobRoleAscSortOrderAscIdAsc(Long branchId, String dayType);

    void deleteAllByBranchId(Long branchId);
}
