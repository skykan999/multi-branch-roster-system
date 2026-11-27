package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.AppUser;
import tw.roster.app.domain.AvailabilityDay;
import tw.roster.app.domain.PublishedSchedule;
import tw.roster.app.domain.ShiftChangeRequest;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.repository.AppUserRepository;
import tw.roster.app.repository.AvailabilityDayRepository;
import tw.roster.app.repository.PublishedScheduleRepository;
import tw.roster.app.repository.ShiftChangeRequestRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class HqOverviewService {
    private final BranchService branchService;
    private final UserAccountService userAccountService;
    private final AppUserRepository userRepository;
    private final AvailabilityService availabilityService;
    private final AvailabilityDayRepository availabilityDayRepository;
    private final PublishedScheduleRepository publishedScheduleRepository;
    private final ShiftChangeRequestRepository shiftChangeRequestRepository;

    public HqOverviewService(BranchService branchService,
                             UserAccountService userAccountService,
                             AppUserRepository userRepository,
                             AvailabilityService availabilityService,
                             AvailabilityDayRepository availabilityDayRepository,
                             PublishedScheduleRepository publishedScheduleRepository,
                             ShiftChangeRequestRepository shiftChangeRequestRepository) {
        this.branchService = branchService;
        this.userAccountService = userAccountService;
        this.userRepository = userRepository;
        this.availabilityService = availabilityService;
        this.availabilityDayRepository = availabilityDayRepository;
        this.publishedScheduleRepository = publishedScheduleRepository;
        this.shiftChangeRequestRepository = shiftChangeRequestRepository;
    }

    @Transactional(readOnly = true)
    public List<String> findMissingReporters(Long branchId, LocalDate from, LocalDate to) {
        List<String> activeEmployees = userAccountService.listActiveEmployeeNamesByBranch(branchId);
        if (activeEmployees.isEmpty()) return List.of();
        Set<String> reported = availabilityService.findBetween(branchId, from, to).stream()
                .map(AvailabilityDtos.DayResponse::employeeName)
                .map(String::toLowerCase)
                .collect(Collectors.toSet());
        return activeEmployees.stream()
                .filter(name -> !reported.contains(name.toLowerCase()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<BranchOverview> getOverview(LocalDate from, LocalDate to) {
        List<BranchService.BranchItem> branches = branchService.listAll();

        // Batch query 1: all active EMPLOYEE users grouped by branchId
        Map<Long, List<String>> activeEmpsByBranch = userRepository.findAllByOrderByRoleDescDisplayNameAsc().stream()
                .filter(u -> u.isActive() && "EMPLOYEE".equals(u.getRole()) && u.getBranchId() != null)
                .collect(Collectors.groupingBy(AppUser::getBranchId,
                        Collectors.mapping(AppUser::getEffectiveRosterName, Collectors.toList())));

        // Batch query 2: all availability records in [from, to] grouped by branchId
        Map<Long, Set<String>> reportedByBranch = availabilityDayRepository
                .findAllByWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(from, to).stream()
                .filter(d -> d.getBranchId() != null)
                .collect(Collectors.groupingBy(AvailabilityDay::getBranchId,
                        Collectors.mapping(d -> d.getEmployeeName().toLowerCase(), Collectors.toSet())));

        // Batch query 3: all schedules for [from, to]
        Map<Long, PublishedSchedule> scheduleByBranch = publishedScheduleRepository
                .findAllByPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(from, to)
                .stream()
                .filter(s -> s.getPeriodFrom().equals(from) && s.getPeriodTo().equals(to))
                .collect(Collectors.toMap(PublishedSchedule::getBranchId, s -> s, (a, b) -> b));

        // Batch query 4: all pending shift-change requests grouped by branchId
        Map<Long, Long> pendingReqsByBranch = shiftChangeRequestRepository.findAllByStatus("PENDING").stream()
                .collect(Collectors.groupingBy(ShiftChangeRequest::getBranchId, Collectors.counting()));

        return branches.stream().map(b -> {
            List<String> activeEmps = activeEmpsByBranch.getOrDefault(b.id(), List.of());
            Set<String> reportedNames = reportedByBranch.getOrDefault(b.id(), Set.of());
            int reportedCount = (int) activeEmps.stream()
                    .filter(name -> reportedNames.contains(name.toLowerCase()))
                    .count();
            int missingCount = Math.max(0, activeEmps.size() - reportedCount);

            PublishedSchedule sched = scheduleByBranch.get(b.id());
            String status = sched == null ? "NONE" : sched.getStatus();
            int req = 0, assigned = 0;
            String updatedAt = null;
            if (sched != null) {
                req = (int) sched.getEntries().stream().filter(e -> e.isRequired()).count();
                assigned = (int) sched.getEntries().stream().filter(e -> e.isRequired() && e.isAssigned()).count();
                updatedAt = sched.getUpdatedAt().toString();
            }
            int pendingReqs = pendingReqsByBranch.getOrDefault(b.id(), 0L).intValue();

            return new BranchOverview(
                    b.id(), b.name(), activeEmps.size(), reportedCount, missingCount,
                    status, req, assigned, Math.max(0, req - assigned), pendingReqs, updatedAt);
        }).toList();
    }

    public record BranchOverview(Long branchId, String branchName, int totalEmployees,
                                 int reportedEmployees, int missingEmployees,
                                 String scheduleStatus, int requiredSlots,
                                 int assignedRequiredSlots, int missingRequiredSlots,
                                 int pendingRequests, String updatedAt) { }
}
