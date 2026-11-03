package tw.roster.app.service;

import org.springframework.stereotype.Service;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.RosterScheduleDtos;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RosterScheduleService {
    private static final List<String> ROLES = List.of("內場", "外場");

    private final AvailabilityService availabilityService;
    private final EmployeePriorityService priorityService;

    public RosterScheduleService(AvailabilityService availabilityService,
                                EmployeePriorityService priorityService) {
        this.availabilityService = availabilityService;
        this.priorityService = priorityService;
    }

    public RosterScheduleDtos.ScheduleResponse generate(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
        List<AvailabilityDtos.DayResponse> records = availabilityService.findBetween(from, to);
        Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> byDate = new HashMap<>();
        records.forEach(day -> byDate.computeIfAbsent(day.date(), ignored -> new HashMap<>())
                .put(day.employeeName(), day));
        Set<String> priorities = priorityService.findPrioritizedNames();
        Map<String, Integer> assignedCounts = new HashMap<>();
        List<RosterScheduleDtos.Entry> entries = new ArrayList<>();

        for (LocalDate date : from.datesUntil(to.plusDays(1)).toList()) {
            boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY
                    || date.getDayOfWeek() == DayOfWeek.SUNDAY;
            Map<String, AvailabilityDtos.DayResponse> candidates = byDate.getOrDefault(date, Map.of());
            List<SlotRequirement> requirements = new ArrayList<>(requirementsFor(weekend));
            requirements.sort(Comparator.comparingLong(
                    (SlotRequirement requirement) -> exactCandidateCount(candidates, requirement)));
            Map<String, List<ScheduledShift>> assignedToday = new HashMap<>();

            for (SlotRequirement requirement : requirements) {
                AvailabilityDtos.DayResponse selected = candidates.values().stream()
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

                ShiftOption selectedOption = requirement.options().stream()
                        .filter(option -> canAssign(selected, requirement.shift(), requirement.jobRole(),
                                option, assignedToday))
                        .findFirst().orElseThrow();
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

    private List<SlotRequirement> requirementsFor(boolean weekend) {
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
                if (role.equals("外場")) {
                    addFixed(slots, "晚班", role, true, option("18:00", "22:00"));
                }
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
