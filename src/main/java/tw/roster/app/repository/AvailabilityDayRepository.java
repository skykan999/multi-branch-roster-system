package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.AvailabilityDay;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AvailabilityDayRepository extends JpaRepository<AvailabilityDay, Long> {
    Optional<AvailabilityDay> findByEmployeeNameAndWorkDate(String employeeName, LocalDate workDate);

    List<AvailabilityDay> findAllByWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(
            LocalDate from, LocalDate to);
}
