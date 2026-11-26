package tw.roster.app.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.AvailabilityDay;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AvailabilityDayRepository extends JpaRepository<AvailabilityDay, Long> {
    @EntityGraph(attributePaths = "slots")
    Optional<AvailabilityDay> findByEmployeeNameAndWorkDate(String employeeName, LocalDate workDate);

    @EntityGraph(attributePaths = "slots")
    List<AvailabilityDay> findAllByWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(
            LocalDate from, LocalDate to);

    @EntityGraph(attributePaths = "slots")
    List<AvailabilityDay> findAllByBranchIdAndWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(
            Long branchId, LocalDate from, LocalDate to);

    @EntityGraph(attributePaths = "slots")
    List<AvailabilityDay> findAllByEmployeeNameAndWorkDateBetweenOrderByWorkDateAsc(
            String employeeName, LocalDate from, LocalDate to);

    Optional<AvailabilityDay> findTopByEmployeeNameOrderByUpdatedAtDesc(String employeeName);

    @EntityGraph(attributePaths = "slots")
    List<AvailabilityDay> findAllByEmployeeNameAndUpdatedAtGreaterThanEqualOrderByWorkDateAsc(
            String employeeName, LocalDateTime since);
}
