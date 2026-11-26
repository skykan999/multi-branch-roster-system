package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.AttendanceRecord;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {
    Optional<AttendanceRecord> findFirstByUsernameAndClockOutIsNullOrderByClockInDesc(String username);

    List<AttendanceRecord> findTop30ByUsernameOrderByClockInDesc(String username);

    List<AttendanceRecord> findAllByBranchIdAndWorkDateBetweenOrderByWorkDateAscClockInAsc(
            Long branchId, LocalDate from, LocalDate to);
}
