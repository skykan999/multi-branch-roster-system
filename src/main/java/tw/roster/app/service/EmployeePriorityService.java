package tw.roster.app.service;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
import tw.roster.app.domain.EmployeePriority;
import tw.roster.app.repository.EmployeePriorityRepository;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

@Service
public class EmployeePriorityService {
    private final EmployeePriorityRepository repository;

    public EmployeePriorityService(EmployeePriorityRepository repository) {
        this.repository = repository;
    }

    public Set<String> findPrioritizedNames() {
        Set<String> names = new LinkedHashSet<>();
        repository.findAll().forEach(priority -> names.add(priority.getEmployeeName()));
        return names;
    }

    @Transactional
    public void setPriority(String name, boolean prioritized) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("員工姓名不可空白");
        }
        String normalized = name.trim();
        if (prioritized) {
            repository.save(new EmployeePriority(normalized, LocalDateTime.now()));
        } else {
            repository.deleteById(normalized);
        }
    }
}
