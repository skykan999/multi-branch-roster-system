package tw.roster.app.service;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
import tw.roster.app.domain.EmployeePriority;
import tw.roster.app.repository.EmployeePriorityRepository;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.StreamSupport;

@Service
public class EmployeePriorityService {
    private final EmployeePriorityRepository repository;

    public EmployeePriorityService(EmployeePriorityRepository repository) {
        this.repository = repository;
    }

    public Map<String, EmployeePriority> findAllByName() {
        Map<String, EmployeePriority> byName = new LinkedHashMap<>();
        repository.findAll().forEach(priority -> byName.put(priority.getEmployeeName(), priority));
        return byName;
    }

    public Set<String> findPrioritizedNames() {
        Set<String> names = new LinkedHashSet<>();
        repository.findAll().forEach(priority -> names.add(priority.getEmployeeName()));
        return names;
    }

    public String findPriorityRole(String name) {
        return repository.findById(name).map(EmployeePriority::getPriorityRole).orElse(null);
    }

    public Integer findPriorityRank(String name) {
        return repository.findById(name).map(EmployeePriority::getPriorityRank).orElse(null);
    }

    public Map<String, Integer> findPriorityRanks() {
        Map<String, Integer> ranks = new LinkedHashMap<>();
        repository.findAll().forEach(priority -> ranks.put(priority.getEmployeeName(), priority.getPriorityRank()));
        return ranks;
    }

    @Transactional
    public void setPriority(String name, boolean prioritized) {
        setPriority(name, prioritized, null);
    }

    @Transactional
    public void setPriority(String name, boolean prioritized, String priorityRole) {
        setPriority(name, prioritized, priorityRole, null);
    }

    @Transactional
    public void setPriority(String name, boolean prioritized, String priorityRole, Integer priorityRank) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("員工姓名不可空白");
        }
        String normalized = name.trim();
        String normalizedRole = priorityRole == null || priorityRole.isBlank() ? null : priorityRole.trim();
        if (normalizedRole != null && !Set.of("內場", "外場").contains(normalizedRole)) {
            throw new IllegalArgumentException("優先職務只能選內場或外場");
        }
        if (priorityRank != null && priorityRank < 1) {
            throw new IllegalArgumentException("優先等級必須是正整數");
        }
        if (prioritized) {
            EmployeePriority priority = repository.findById(normalized)
                    .orElseGet(() -> new EmployeePriority(normalized, LocalDateTime.now(), normalizedRole,
                            priorityRank == null ? nextPriorityRank() : priorityRank));
            Integer rank = priorityRank == null ? priority.getPriorityRank() : priorityRank;
            if (rank == null) rank = nextPriorityRank();
            priority.updatePriority(normalizedRole, rank, LocalDateTime.now());
            repository.save(priority);
        } else {
            repository.deleteById(normalized);
        }
    }

    private int nextPriorityRank() {
        return StreamSupport.stream(repository.findAll().spliterator(), false)
                .map(EmployeePriority::getPriorityRank)
                .filter(rank -> rank != null)
                .mapToInt(Integer::intValue)
                .max().orElse(0) + 1;
    }
}
