package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.ScheduleAuditLog;

import java.util.List;

public interface ScheduleAuditLogRepository extends JpaRepository<ScheduleAuditLog, Long> {
    List<ScheduleAuditLog> findTop30ByBranchIdOrderByCreatedAtDescIdDesc(Long branchId);
}
