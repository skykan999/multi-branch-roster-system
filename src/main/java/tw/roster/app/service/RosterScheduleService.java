package tw.roster.app.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.domain.EmployeePriority;
import tw.roster.app.domain.ShiftRequirement;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.RosterScheduleDtos;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RosterScheduleService {
    public static final int MAX_RANGE_DAYS = 62;
    private static final List<String> ROLES = List.of("內場", "外場");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final AvailabilityService availabilityService;
    private final EmployeePriorityService priorityService;
    private final ShiftRequirementService shiftRequirementService;
    private final SpecialDateService specialDateService;

    public RosterScheduleService(AvailabilityService availabilityService,
                                 EmployeePriorityService priorityService) {
        this(availabilityService, priorityService, null, null);
    }

    public RosterScheduleService(AvailabilityService availabilityService,
                                 EmployeePriorityService priorityService,
                                 ShiftRequirementService shiftRequirementService) {
        this(availabilityService, priorityService, shiftRequirementService, null);
    }

    @Autowired
    public RosterScheduleService(AvailabilityService availabilityService,
                                 EmployeePriorityService priorityService,
                                 ShiftRequirementService shiftRequirementService,
                                 SpecialDateService specialDateService) {
        this.availabilityService = availabilityService;
        this.priorityService = priorityService;
        this.shiftRequirementService = shiftRequirementService;
        this.specialDateService = specialDateService;
    }

    public RosterScheduleDtos.ScheduleResponse generate(LocalDate from, LocalDate to) {
        validateRange(from, to);
        return generate(null, from, to, availabilityService.findBetween(from, to));
    }

    public RosterScheduleDtos.ScheduleResponse generate(Long branchId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        return generate(branchId, from, to, availabilityService.findBetween(branchId, from, to));
    }

    public RosterScheduleDtos.ScheduleResponse generate(LocalDate from, LocalDate to,
                                                        List<AvailabilityDtos.DayResponse> records) {
        return generate(null, from, to, records);
    }

    public RosterScheduleDtos.ScheduleResponse generate(Long branchId, LocalDate from, LocalDate to,
                                                        List<AvailabilityDtos.DayResponse> records) {
        validateRange(from, to);
        Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> byDate = new HashMap<>();
        records.forEach(day -> byDate.computeIfAbsent(day.date(), ignored -> new HashMap<>())
                .put(day.employeeName(), day));
        Map<String, EmployeePriority> priorityMap = priorityService.findAllByName();
        Set<String> priorities = new HashSet<>();
        Map<String, String> selectedPriorityRoles = new HashMap<>();
        Map<String, Integer> priorityRanks = new HashMap<>();
        if (priorityMap != null && !priorityMap.isEmpty()) {
            priorities.addAll(priorityMap.keySet());
            priorityMap.forEach((name, priority) -> {
                selectedPriorityRoles.put(name, priority.getPriorityRole());
                priorityRanks.put(name, priority.getPriorityRank());
            });
        } else {
            Set<String> names = priorityService.findPrioritizedNames();
            if (names != null) priorities.addAll(names);
            priorities.forEach(name -> selectedPriorityRoles.put(name, priorityService.findPriorityRole(name)));
            Map<String, Integer> ranks = priorityService.findPriorityRanks();
            if (ranks != null) priorityRanks.putAll(ranks);
        }
        Map<String, Integer> assignedCounts = new HashMap<>();
        List<RosterScheduleDtos.Entry> entries = new ArrayList<>();
        List<SlotRequirement> weekdayRequirements = requirementsFor(branchId, false);
        List<SlotRequirement> weekendRequirements = requirementsFor(branchId, true);
        Map<LocalDate, String> specialModes = specialDateService != null
                ? specialDateService.resolveDayModes(branchId, from, to)
                : Map.of();

        for (LocalDate date : from.datesUntil(to.plusDays(1)).toList()) {
            String specialMode = specialModes.get(date);
            if ("CLOSED".equals(specialMode)) {
                continue;
            }
            boolean weekend = "HOLIDAY".equals(specialMode) ? true
                    : ("WEEKDAY".equals(specialMode) ? false
                    : (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY));
            Map<String, AvailabilityDtos.DayResponse> candidates = new HashMap<>(byDate.getOrDefault(date, Map.of()));
            List<SlotRequirement> requirements = new ArrayList<>(weekend ? weekendRequirements : weekdayRequirements);
            Map<String, List<ScheduledShift>> assignedToday = new HashMap<>();
            int firstPriorityEntry = entries.size();
            reservePriorityShifts(date, weekend, candidates, priorities, priorityRanks, selectedPriorityRoles,
                    requirements, assignedToday, entries);
            int lastPriorityEntry = entries.size();
            Set<String> claimedPriorityShifts = new HashSet<>();
            requirements.sort(Comparator.comparing((SlotRequirement requirement) -> !requirement.required())
                    .thenComparingLong(requirement -> exactCandidateCount(candidates, requirement)));

            for (SlotRequirement requirement : requirements) {
                boolean coveredByPriority = false;
                for (int i = firstPriorityEntry; i < lastPriorityEntry; i++) {
                    RosterScheduleDtos.Entry entry = entries.get(i);
                    String shiftKey = entry.employeeName() + ":" + requirement.shift();
                    if (entry.jobRole().equals(requirement.jobRole())
                            && (entry.shift().equals("早班") ? "EARLY" : "EVENING").equals(requirement.shift())
                            && !claimedPriorityShifts.contains(shiftKey)
                            && requirement.options().stream().anyMatch(option ->
                            toMinutes(entry.start()) <= toMinutes(option.start())
                                    && normalizedEnd(new ShiftOption(entry.start(), entry.end())) >= normalizedEnd(option))) {
                        entries.set(i, new RosterScheduleDtos.Entry(entry.date(), entry.shift(), entry.jobRole(),
                                entry.start(), entry.end(), entry.employeeName(), true, requirement.required(), true));
                        claimedPriorityShifts.add(shiftKey);
                        coveredByPriority = true;
                        break;
                    }
                }
                if (coveredByPriority) continue;
                AvailabilityDtos.DayResponse selected = candidates.values().stream()
                        .filter(day -> !priorities.contains(day.employeeName()))
                        .filter(day -> day.jobRole().equals(requirement.jobRole())
                                || day.jobRole().equals("內外場"))
                        .filter(day -> day.status() == AvailabilityStatus.AVAILABLE)
                        .filter(day -> shiftIsAvailable(day, requirement.shift()))
                        .filter(day -> requirement.options().stream()
                                .anyMatch(option -> canAssign(day, requirement.shift(), requirement.jobRole(),
                                        option, assignedToday)))
                        .sorted(Comparator
                                .comparing((AvailabilityDtos.DayResponse day) -> !priorities.contains(day.employeeName()))
                                .thenComparing(day -> day.jobRole().equals(requirement.jobRole()) ? 0 : 1)
                                .thenComparingInt(day -> assignedCounts.getOrDefault(day.employeeName(), 0))
                                .thenComparing(AvailabilityDtos.DayResponse::employeeName,
                                        String.CASE_INSENSITIVE_ORDER))
                        .findFirst().orElse(null);

                if (selected == null) {
                    ShiftOption displayOption = requirement.options().get(0);
                    entries.add(new RosterScheduleDtos.Entry(date, requirement.shiftLabel(),
                            requirement.jobRole(), displayOption.start(), displayOption.end(), "", false,
                            requirement.required(), false));
                    continue;
                }

                ShiftOption selectedOption = reportedOption(weekend, selected, requirement)
                        .filter(option -> canAssign(selected, requirement.shift(), requirement.jobRole(),
                                option, assignedToday))
                        .orElseGet(() -> requirement.options().stream()
                                .filter(option -> canAssign(selected, requirement.shift(), requirement.jobRole(),
                                        option, assignedToday))
                                .findFirst().orElseThrow());
                assignedToday.computeIfAbsent(selected.employeeName(), ignored -> new ArrayList<>())
                        .add(new ScheduledShift(requirement.shift(), requirement.jobRole(), selectedOption));
                assignedCounts.merge(selected.employeeName(), 1, Integer::sum);
                entries.add(new RosterScheduleDtos.Entry(date, requirement.shiftLabel(),
                        requirement.jobRole(), selectedOption.start(), selectedOption.end(),
                        selected.employeeName(), priorities.contains(selected.employeeName()),
                        requirement.required(), true));
            }
        }

        int required = (int) entries.stream().filter(RosterScheduleDtos.Entry::required).count();
        int assignedRequired = (int) entries.stream()
                .filter(entry -> entry.required() && entry.assigned()).count();
        List<RosterScheduleDtos.Employee> employees = records.stream()
                .map(day -> new RosterScheduleDtos.Employee(day.employeeName(), day.jobRole(),
                        priorities.contains(day.employeeName())))
                .distinct()
                .sorted(Comparator.comparing(RosterScheduleDtos.Employee::jobRole)
                        .thenComparing(RosterScheduleDtos.Employee::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new RosterScheduleDtos.ScheduleResponse(required, assignedRequired,
                required - assignedRequired, List.copyOf(entries), employees);
    }

    private void reservePriorityShifts(LocalDate date, boolean weekend,
                                       Map<String, AvailabilityDtos.DayResponse> candidates, Set<String> priorities,
                                       Map<String, Integer> priorityRanks,
                                       Map<String, String> selectedPriorityRoles,
                                       List<SlotRequirement> requirements, Map<String, List<ScheduledShift>> assignedToday,
                                       List<RosterScheduleDtos.Entry> entries) {
        Map<String, Integer> reservedPrioritySlots = new HashMap<>();
        for (AvailabilityDtos.DayResponse day : candidates.values().stream()
                .filter(day -> priorities.contains(day.employeeName()) && day.status() == AvailabilityStatus.AVAILABLE)
                .sorted(Comparator.comparingInt((AvailabilityDtos.DayResponse day) -> {
                            Integer rank = priorityRanks.get(day.employeeName());
                            return rank == null ? Integer.MAX_VALUE : rank;
                        })
                        .thenComparing(AvailabilityDtos.DayResponse::employeeName, String.CASE_INSENSITIVE_ORDER))
                .toList()) {
            for (String shift : List.of("EARLY", "EVENING")) {
                if (!shiftIsAvailable(day, shift)) continue;
                String role = selectedPriorityRoles.get(day.employeeName());
                if (role == null || !ROLES.contains(role)
                        || !(day.jobRole().equals("內外場") || day.jobRole().equals(role))) {
                    role = day.jobRole();
                }
                if (role.equals("內外場")) {
                    role = requirements.stream().filter(requirement -> requirement.shift().equals(shift))
                            .filter(requirement -> requirement.required()
                                    && reservedPrioritySlots.getOrDefault(shift + ":" + requirement.jobRole(), 0)
                                    < requirements.stream().filter(candidate -> candidate.required()
                                            && candidate.shift().equals(shift)
                                            && candidate.jobRole().equals(requirement.jobRole())).count())
                            .min(Comparator.comparingLong(requirement -> exactCandidateCount(candidates, requirement)))
                            .map(SlotRequirement::jobRole).orElse(null);
                }
                if (role == null || !ROLES.contains(role)) continue;
                String selectedRole = role;
                String capacityKey = shift + ":" + selectedRole;
                int capacity = (int) requirements.stream()
                        .filter(requirement -> requirement.required()
                                && requirement.shift().equals(shift)
                                && requirement.jobRole().equals(selectedRole))
                        .count();
                if (reservedPrioritySlots.getOrDefault(capacityKey, 0) >= capacity) continue;
                int shiftStart = shift.equals("EARLY") ? 11 * 60 : (weekend ? 16 : 17) * 60;
                int shiftEnd = shift.equals("EARLY") ? (weekend ? 17 : 15) * 60
                        : 24 * 60;
                List<ShiftOption> options = new ArrayList<>();
                for (AvailabilityDtos.SlotResponse slot : day.slots()) {
                    int start = Math.max(shiftStart, toMinutes(slot.start()));
                    int end = Math.min(shiftEnd, normalizedEnd(new ShiftOption(slot.start(), slot.end())));
                    if (start < end) options.add(new ShiftOption(time(start), time(end)));
                }
                if (options.isEmpty()) {
                    continue;
                }
                options.sort(Comparator.comparingInt(option -> toMinutes(option.start())));
                List<ShiftOption> merged = new ArrayList<>();
                for (ShiftOption option : options) {
                    if (!merged.isEmpty() && toMinutes(option.start()) <= normalizedEnd(merged.getLast())) {
                        ShiftOption previous = merged.removeLast();
                        merged.add(new ShiftOption(previous.start(), time(Math.max(normalizedEnd(previous), normalizedEnd(option)))));
                    } else {
                        merged.add(option);
                    }
                }
                List<ShiftOption> reservedOptions = new ArrayList<>();
                for (ShiftOption option : merged) {
                    int start = toMinutes(option.start()), end = normalizedEnd(option);
                    for (ScheduledShift occupied : assignedToday.getOrDefault(day.employeeName(), List.of())) {
                        if (start < normalizedEnd(occupied.option()) && toMinutes(occupied.option().start()) < end) {
                            start = Math.max(start, normalizedEnd(occupied.option()));
                        }
                    }
                    if (start >= end) continue;
                    reservedOptions.add(new ShiftOption(time(start), time(end)));
                }
                if (reservedOptions.isEmpty()) continue;
                reservedPrioritySlots.merge(capacityKey, 1, Integer::sum);
                for (ShiftOption reserved : reservedOptions) {
                    assignedToday.computeIfAbsent(day.employeeName(), ignored -> new ArrayList<>())
                            .add(new ScheduledShift(shift, selectedRole, reserved));
                    entries.add(new RosterScheduleDtos.Entry(date, shift.equals("EARLY") ? "早班" : "晚班", selectedRole,
                            reserved.start(), reserved.end(), day.employeeName(), true, false, true));
                }
            }
        }
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("查詢區間不可超過 " + MAX_RANGE_DAYS + " 天");
        }
    }

    private String time(int minutes) {
        return LocalTime.of((minutes / 60) % 24, minutes % 60).toString();
    }

    private java.util.Optional<ShiftOption> reportedOption(boolean weekend,
                                                            AvailabilityDtos.DayResponse day,
                                                            SlotRequirement requirement) {
        int shiftStart = requirement.shift().equals("EARLY")
                ? 11 * 60
                : (weekend ? 16 : 17) * 60;
        int shiftEnd = requirement.shift().equals("EARLY")
                ? (weekend ? 17 : 15) * 60
                : 24 * 60;
        return day.slots().stream()
                .map(slot -> {
                    int start = Math.max(shiftStart, toMinutes(slot.start()));
                    int end = Math.min(shiftEnd,
                            normalizedEnd(new ShiftOption(slot.start(), slot.end())));
                    return start < end ? new ShiftOption(time(start), time(end)) : null;
                })
                .filter(java.util.Objects::nonNull)
                .filter(option -> requirement.options().stream().anyMatch(standard ->
                        toMinutes(option.start()) <= toMinutes(standard.start())
                                && normalizedEnd(option) >= normalizedEnd(standard)))
                .findFirst();
    }

    private List<SlotRequirement> requirementsFor(Long branchId, boolean weekend) {
        if (shiftRequirementService != null) {
            List<ShiftRequirement> configured = branchId == null
                    ? shiftRequirementService.findForDay(weekend)
                    : shiftRequirementService.findForDay(branchId, weekend);
            if (configured != null && !configured.isEmpty()) {
                List<SlotRequirement> slots = new ArrayList<>();
                for (ShiftRequirement rule : configured) {
                    List<ShiftOption> options = new ArrayList<>();
                    options.add(option(rule.getStartTime().format(HH_MM), rule.getEndTime().format(HH_MM)));
                    if (rule.getAltStartTime() != null && rule.getAltEndTime() != null) {
                        options.add(option(rule.getAltStartTime().format(HH_MM), rule.getAltEndTime().format(HH_MM)));
                    }
                    String shift = rule.getShiftLabel().equals("早班") ? "EARLY" : "EVENING";
                    for (int i = 0; i < rule.getHeadcount(); i++) {
                        slots.add(new SlotRequirement(rule.getShiftLabel(), shift, rule.getJobRole(),
                                List.copyOf(options), rule.isRequired()));
                    }
                }
                return slots;
            }
        }
        List<SlotRequirement> slots = new ArrayList<>();
        for (String role : ROLES) {
            if (weekend) {
                addFixed(slots, "早班", role, true, option("11:00", "15:00"),
                        option("11:00", "15:00"), option("11:30", "15:00"), option("12:00", "16:00"));
            } else {
                addFixed(slots, "早班", role, true, option("11:00", "15:00"), option("11:00", "15:00"));
            }
        }

        for (String role : ROLES) {
            if (weekend) {
                addFixed(slots, "晚班", role, true, option("16:00", "21:00"),
                        option("17:00", "21:00"), option("17:30", "22:00"));
                addChoice(slots, "晚班", role, true,
                        option("18:00", "00:00"), option("18:00", "22:00"));
            } else {
                addFixed(slots, "晚班", role, true,
                        option("17:00", "21:00"), option("17:30", "21:00"));
                addChoice(slots, "晚班", role, true,
                        option("18:00", "22:00"), option("18:00", "00:00"));
            }
            addChoice(slots, "打烊", role, false,
                    option("20:00", "00:00"), option("21:00", "00:00"));
        }
        return slots;
    }

    private void addFixed(List<SlotRequirement> slots, String shift, String role,
                          boolean required, ShiftOption... options) {
        for (ShiftOption option : options) addChoice(slots, shift, role, required, option);
    }

    private void addChoice(List<SlotRequirement> slots, String shift, String role,
                           boolean required, ShiftOption... options) {
        slots.add(new SlotRequirement(shift, shift.equals("早班") ? "EARLY" : "EVENING",
                role, List.of(options), required));
    }

    private ShiftOption option(String start, String end) {
        return new ShiftOption(start, end);
    }

    private boolean shiftIsAvailable(AvailabilityDtos.DayResponse day, String shift) {
        if (shift.equals("EARLY")) return !day.earlyUnavailable();
        if (shift.equals("EVENING")) return !day.eveningUnavailable();
        return true;
    }

    private boolean covers(AvailabilityDtos.DayResponse day, ShiftOption option) {
        int requiredStart = toMinutes(option.start());
        int requiredEnd = toMinutes(option.end());
        if (requiredEnd == 0) requiredEnd = 24 * 60;
        for (AvailabilityDtos.SlotResponse slot : day.slots()) {
            int availableStart = toMinutes(slot.start());
            int availableEnd = toMinutes(slot.end());
            if (availableEnd == 0) availableEnd = 24 * 60;
            else if (availableEnd < availableStart) availableEnd += 24 * 60;
            if (availableStart <= requiredStart && availableEnd >= requiredEnd) return true;
        }
        return false;
    }

    private boolean canAssign(AvailabilityDtos.DayResponse day, String shift, String jobRole, ShiftOption option,
                              Map<String, List<ScheduledShift>> assignedToday) {
        if (!covers(day, option)) return false;
        return assignedToday.getOrDefault(day.employeeName(), List.of()).stream()
                .allMatch(assigned -> (!assigned.shift().equals(shift) || assigned.jobRole().equals(jobRole))
                        && !overlaps(assigned.option(), option));
    }

    private long exactCandidateCount(Map<String, AvailabilityDtos.DayResponse> candidates,
                                     SlotRequirement requirement) {
        return candidates.values().stream()
                .filter(day -> day.jobRole().equals(requirement.jobRole()))
                .filter(day -> day.status() == AvailabilityStatus.AVAILABLE)
                .filter(day -> shiftIsAvailable(day, requirement.shift()))
                .filter(day -> requirement.options().stream().anyMatch(option -> covers(day, option)))
                .count();
    }

    private boolean overlaps(ShiftOption first, ShiftOption second) {
        int firstStart = toMinutes(first.start());
        int firstEnd = normalizedEnd(first);
        int secondStart = toMinutes(second.start());
        int secondEnd = normalizedEnd(second);
        return firstStart < secondEnd && secondStart < firstEnd;
    }

    private int normalizedEnd(ShiftOption option) {
        int end = toMinutes(option.end());
        if (end == 0) return 24 * 60;
        return end < toMinutes(option.start()) ? end + 24 * 60 : end;
    }

    private int toMinutes(String time) {
        LocalTime parsed = LocalTime.parse(time);
        return parsed.getHour() * 60 + parsed.getMinute();
    }

    private record ShiftOption(String start, String end) { }

    private record ScheduledShift(String shift, String jobRole, ShiftOption option) { }

    private record SlotRequirement(String shiftLabel, String shift, String jobRole,
                                   List<ShiftOption> options, boolean required) { }
}
