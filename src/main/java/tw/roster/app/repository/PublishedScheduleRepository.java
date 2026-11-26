package tw.roster.app.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.PublishedSchedule;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PublishedScheduleRepository extends JpaRepository<PublishedSchedule, Long> {
    @EntityGraph(attributePaths = "entries")
    Optional<PublishedSchedule> findByPeriodFromAndPeriodTo(LocalDate periodFrom, LocalDate periodTo);

    @EntityGraph(attributePaths = "entries")
    Optional<PublishedSchedule> findByBranchIdAndPeriodFromAndPeriodTo(Long branchId, LocalDate periodFrom, LocalDate periodTo);

    @EntityGraph(attributePaths = "entries")
    List<PublishedSchedule> findAllByStatusAndPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(
            String status, LocalDate from, LocalDate to);

    @EntityGraph(attributePaths = "entries")
    List<PublishedSchedule> findAllByPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(
            LocalDate from, LocalDate to);
}
