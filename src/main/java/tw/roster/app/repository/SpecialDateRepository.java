package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.SpecialDate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SpecialDateRepository extends JpaRepository<SpecialDate, Long> {
    List<SpecialDate> findAllByBranchIdIsNullOrBranchIdOrderBySpecialDateAsc(Long branchId);

    List<SpecialDate> findAllBySpecialDateBetweenOrderBySpecialDateAsc(LocalDate from, LocalDate to);

    Optional<SpecialDate> findByBranchIdIsNullAndSpecialDate(LocalDate specialDate);

    Optional<SpecialDate> findByBranchIdAndSpecialDate(Long branchId, LocalDate specialDate);
}
