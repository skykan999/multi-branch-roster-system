package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.SubmissionLock;

import java.time.LocalDate;
import java.util.List;

public interface SubmissionLockRepository extends JpaRepository<SubmissionLock, Long> {
    List<SubmissionLock> findAllByOrderByPeriodFromDescIdDesc();

    List<SubmissionLock> findAllByBranchIdOrderByPeriodFromDescIdDesc(Long branchId);

    List<SubmissionLock> findAllByPeriodToGreaterThanEqualOrderByPeriodFromAsc(LocalDate date);

    List<SubmissionLock> findAllByBranchIdAndPeriodToGreaterThanEqualOrderByPeriodFromAsc(Long branchId, LocalDate date);
}
