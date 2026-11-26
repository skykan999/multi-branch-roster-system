package tw.roster.app.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.AvailabilityDay;
import tw.roster.app.domain.AvailabilitySlot;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.repository.AvailabilityDayRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

@Service
public class AvailabilityService {
    private final AvailabilityDayRepository repository;
    private final SubmissionLockService lockService;
    private final SpecialDateService specialDateService;

    public AvailabilityService(AvailabilityDayRepository repository) {
        this(repository, null, null);
    }

    public AvailabilityService(AvailabilityDayRepository repository, SubmissionLockService lockService) {
        this(repository, lockService, null);
    }

    @Autowired
    public AvailabilityService(AvailabilityDayRepository repository,
                               SubmissionLockService lockService,
                               SpecialDateService specialDateService) {
        this.repository = repository;
        this.lockService = lockService;
        this.specialDateService = specialDateService;
    }

    @Transactional
    public int save(AvailabilityDtos.SubmissionRequest request) {
        return save(request, true);
    }

    @Transactional
    public int save(AvailabilityDtos.SubmissionRequest request, boolean bypassLock) {
        return save(request, bypassLock, 1L);
    }

    @Transactional
    public int save(AvailabilityDtos.SubmissionRequest request, boolean bypassLock, Long branchId) {
        Long effectiveBranch = branchId == null ? 1L : branchId;
        if (!bypassLock && lockService != null) {
            List<LocalDate> dates = request.days().stream().map(AvailabilityDtos.DayInput::date).toList();
            lockService.assertDatesUnlocked(effectiveBranch, dates);
        }
        String employeeName = request.employeeName().trim();
        LocalDateTime submittedAt = LocalDateTime.now();
        Map<LocalDate, String> specialModes = resolveSpecialModes(effectiveBranch,
                request.days().stream().map(AvailabilityDtos.DayInput::date).toList());
        Set<java.time.LocalDate> submittedDates = new HashSet<>();
        for (AvailabilityDtos.DayInput input : request.days()) {
            if (!submittedDates.add(input.date())) {
                throw new IllegalArgumentException("同一份回報不可重複選擇相同日期");
            }
            if (input.status() == AvailabilityStatus.UNAVAILABLE
                    && input.slots() != null && !input.slots().isEmpty()) {
                throw new IllegalArgumentException("無法上班的日期不可包含時段");
            }
            List<AvailabilityDtos.SlotInput> slots = input.slots() == null ? List.of() : input.slots();
            AvailabilityStatus status = input.status();
            boolean earlyUnavailable = input.earlyUnavailable();
            boolean eveningUnavailable = input.eveningUnavailable();
            if (status == AvailabilityStatus.AVAILABLE) {
                if (slots.isEmpty()) {
                    status = AvailabilityStatus.UNAVAILABLE;
                } else {
                    validateSlots(slots);
                    boolean weekend = isWeekend(input.date(), specialModes);
                    earlyUnavailable |= !hasInputAvailabilityInShift(weekend, slots, "EARLY");
                    eveningUnavailable |= !hasInputAvailabilityInShift(weekend, slots, "EVENING");
                }
            }
            AvailabilityDay day = repository.findByEmployeeNameAndWorkDate(employeeName, input.date())
                    .orElse(null);
            if (day == null) {
                day = new AvailabilityDay(effectiveBranch, employeeName, input.jobRole(), input.date(), status,
                        earlyUnavailable, eveningUnavailable, submittedAt);
            } else {
                day.setBranchId(effectiveBranch);
            }
            day.update(input.jobRole(), status, earlyUnavailable, eveningUnavailable, submittedAt);
            List<AvailabilityDtos.SlotInput> slotsToSave = status == AvailabilityStatus.AVAILABLE
                    ? slots : List.of();
            List<AvailabilitySlot> replacementSlots = IntStream.range(0, slotsToSave.size())
                    .mapToObj(i -> new AvailabilitySlot(i + 1,
                            slotsToSave.get(i).start(), slotsToSave.get(i).end()))
                    .toList();
            day.replaceSlots(replacementSlots);
            repository.save(day);
        }
        return request.days().size();
    }

    @Transactional(readOnly = true)
    public List<AvailabilityDtos.DayResponse> findBetween(java.time.LocalDate from, java.time.LocalDate to) {
        Map<LocalDate, String> specialModes = specialDateService != null
                ? specialDateService.resolveDayModes(null, from, to) : Map.of();
        return repository.findAllByWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(from, to)
                .stream().map(day -> toDayResponse(day, specialModes))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AvailabilityDtos.DayResponse> findBetween(Long branchId, LocalDate from, LocalDate to) {
        if (branchId == null) return findBetween(from, to);
        Map<LocalDate, String> specialModes = specialDateService != null
                ? specialDateService.resolveDayModes(branchId, from, to) : Map.of();
        return repository.findAllByBranchIdAndWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(branchId, from, to)
                .stream().map(day -> toDayResponse(day, specialModes))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AvailabilityDtos.DayResponse> findForEmployeeBetween(String employeeName, LocalDate from, LocalDate to) {
        if (employeeName == null || employeeName.isBlank()) return List.of();
        Map<LocalDate, String> specialModes = specialDateService != null
                ? specialDateService.resolveDayModes(null, from, to) : Map.of();
        return repository.findAllByEmployeeNameAndWorkDateBetweenOrderByWorkDateAsc(employeeName.trim(), from, to)
                .stream().map(day -> toDayResponse(day, specialModes))
                .toList();
    }

    @Transactional(readOnly = true)
    public LatestSubmission findLatestSubmissionForEmployee(String employeeName) {
        if (employeeName == null || employeeName.isBlank()) {
            return new LatestSubmission(null, List.of());
        }
        String trimmed = employeeName.trim();
        AvailabilityDay latest = repository.findTopByEmployeeNameOrderByUpdatedAtDesc(trimmed).orElse(null);
        if (latest == null) {
            return new LatestSubmission(null, List.of());
        }
        List<AvailabilityDay> batch = repository
                .findAllByEmployeeNameAndUpdatedAtGreaterThanEqualOrderByWorkDateAsc(
                        trimmed, latest.getUpdatedAt().minusSeconds(5));
        Map<LocalDate, String> specialModes = resolveSpecialModes(
                latest.getBranchId(),
                batch.stream().map(AvailabilityDay::getWorkDate).toList());
        List<AvailabilityDtos.DayResponse> days = batch.stream()
                .map(day -> toDayResponse(day, specialModes))
                .toList();
        return new LatestSubmission(latest.getUpdatedAt().toString(), days);
    }

    public record LatestSubmission(String submittedAt, List<AvailabilityDtos.DayResponse> days) { }

    private AvailabilityDtos.DayResponse toDayResponse(AvailabilityDay day, Map<LocalDate, String> specialModes) {
        List<AvailabilityDtos.SlotResponse> slots = day.getSlots().stream()
                .map(slot -> new AvailabilityDtos.SlotResponse(
                        slot.getStartTime().toString(), slot.getEndTime().toString())).toList();
        AvailabilityStatus status = day.getStatus();
        boolean earlyUnavailable = day.isEarlyUnavailable();
        boolean eveningUnavailable = day.isEveningUnavailable();
        if (status == AvailabilityStatus.AVAILABLE) {
            if (slots.isEmpty()) {
                status = AvailabilityStatus.UNAVAILABLE;
            } else {
                boolean weekend = isWeekend(day.getWorkDate(), specialModes);
                earlyUnavailable |= !hasResponseAvailabilityInShift(weekend, slots, "EARLY");
                eveningUnavailable |= !hasResponseAvailabilityInShift(weekend, slots, "EVENING");
            }
        }
        return new AvailabilityDtos.DayResponse(day.getId(), day.getEmployeeName(), day.getJobRole(),
                day.getWorkDate(), status, slots, earlyUnavailable, eveningUnavailable);
    }

    private Map<LocalDate, String> resolveSpecialModes(Long branchId, List<LocalDate> dates) {
        if (specialDateService == null || dates == null || dates.isEmpty()) return Map.of();
        LocalDate min = dates.stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate max = dates.stream().max(LocalDate::compareTo).orElseThrow();
        return specialDateService.resolveDayModes(branchId, min, max);
    }

    private boolean isWeekend(LocalDate date, Map<LocalDate, String> specialModes) {
        String mode = specialModes.get(date);
        if ("HOLIDAY".equals(mode)) return true;
        if ("WEEKDAY".equals(mode)) return false;
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private void validateSlots(List<AvailabilityDtos.SlotInput> slots) {
        int[][] ranges = new int[slots.size()][2];
        for (int i = 0; i < slots.size(); i++) {
            AvailabilityDtos.SlotInput slot = slots.get(i);
            if (slot.start().equals(slot.end())) {
                throw new IllegalArgumentException("時段的開始與結束時間不可相同");
            }
            int start = slot.start().getHour() * 60 + slot.start().getMinute();
            int end = slot.end().getHour() * 60 + slot.end().getMinute();
            if (end == 0 && start > 0) end = 24 * 60;
            else if (end < start) end += 24 * 60;
            ranges[i][0] = start;
            ranges[i][1] = end;
        }
        java.util.Arrays.sort(ranges, java.util.Comparator.comparingInt(r -> r[0]));
        for (int i = 1; i < ranges.length; i++) {
            if (ranges[i][0] < ranges[i - 1][1]) {
                throw new IllegalArgumentException("同一天的可排時段不可重疊");
            }
        }
    }

    private boolean hasInputAvailabilityInShift(boolean weekend,
                                                List<AvailabilityDtos.SlotInput> slots, String shift) {
        return slots.stream().anyMatch(slot -> overlapsShift(weekend, slot.start(), slot.end(), shift));
    }

    private boolean hasResponseAvailabilityInShift(boolean weekend,
                                                   List<AvailabilityDtos.SlotResponse> slots, String shift) {
        return slots.stream().anyMatch(slot -> overlapsShift(weekend, LocalTime.parse(slot.start()),
                LocalTime.parse(slot.end()), shift));
    }

    private boolean overlapsShift(boolean weekend, LocalTime start, LocalTime end, String shift) {
        int shiftStart = shift.equals("EARLY") ? 11 * 60 : (weekend ? 16 : 17) * 60;
        int shiftEnd = shift.equals("EARLY") ? (weekend ? 17 : 15) * 60 : 24 * 60;
        int slotStart = start.getHour() * 60 + start.getMinute();
        int slotEnd = end.getHour() * 60 + end.getMinute();
        if (slotEnd == 0 && slotStart > 0) slotEnd = 24 * 60;
        else if (slotEnd < slotStart) slotEnd += 24 * 60;
        return slotStart < shiftEnd && slotEnd > shiftStart;
    }
}
