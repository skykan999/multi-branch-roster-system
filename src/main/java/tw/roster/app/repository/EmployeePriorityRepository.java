package tw.roster.app.repository;

import org.springframework.data.repository.CrudRepository;
import tw.roster.app.domain.EmployeePriority;

public interface EmployeePriorityRepository extends CrudRepository<EmployeePriority, String> {
}
