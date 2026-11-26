package tw.roster.app.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.RosterScheduleDtos;
import tw.roster.app.export.RosterScheduleExcelExporter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RosterScheduleServiceTest {
    private final LocalDate date = LocalDate.of(2026, 11, 16);
    private AvailabilityService availability;
    private EmployeePriorityService priorities;
    private RosterScheduleService service;

    @BeforeEach
    void setup() {
        availability = mock(AvailabilityService.class);
        priorities = mock(EmployeePriorityService.class);
        service = new RosterScheduleService(availability, priorities);
        when(priorities.findPrioritizedNames()).thenReturn(Set.of("優先員工"));
    }

    private AvailabilityDtos.DayResponse day(LocalDate date, String name, String role,
                                              AvailabilityStatus status, boolean earlyOff, boolean eveningOff,
                                              AvailabilityDtos.SlotResponse... slots) {
        return new AvailabilityDtos.DayResponse(1L, name, role, date, status, List.of(slots), earlyOff, eveningOff);
    }

    private AvailabilityDtos.SlotResponse slot(String start, String end) {
        return new AvailabilityDtos.SlotResponse(start, end);
    }

    private RosterScheduleDtos.ScheduleResponse generate(List<AvailabilityDtos.DayResponse> records, LocalDate to) {
        when(availability.findBetween(any(), any())).thenReturn(records);
        return service.generate(date, to);
    }

    private List<RosterScheduleDtos.Entry> assigned(RosterScheduleDtos.ScheduleResponse result) {
        return result.entries().stream().filter(RosterScheduleDtos.Entry::assigned).toList();
    }

    @Test
    void priorityUsesReportedTimeEvenWhenItDoesNotCoverAFixedSlot() {
        var result = generate(List.of(day(date, "優先員工", "內場", AvailabilityStatus.AVAILABLE,
                false, false, slot("18:30", "22:00"))), date);
        assertTrue(assigned(result).stream().anyMatch(e -> e.shift().equals("晚班")
                && e.start().equals("18:30") && e.end().equals("22:00") && e.priority()));
        assertTrue(assigned(result).stream().noneMatch(e -> e.shift().equals("早班")),
                "Unreported early shift must not be scheduled");
        assertEquals(10, result.requiredSlots());
        assertEquals(0, result.assignedRequiredSlots(), "Partial coverage must not hide a required shortage");
    }

    @Test
    void priorityEmployeesAreReservedInConfiguredRankOrder() {
        when(priorities.findPrioritizedNames()).thenReturn(Set.of("第二優先", "第一優先"));
        when(priorities.findPriorityRanks()).thenReturn(Map.of("第二優先", 2, "第一優先", 1));
        var result = generate(List.of(
                day(date, "第二優先", "內場", AvailabilityStatus.AVAILABLE, false, false, slot("11:00", "15:00")),
                day(date, "第一優先", "內場", AvailabilityStatus.AVAILABLE, false, false, slot("11:00", "15:00"))), date);
        var early = assigned(result).stream().filter(entry -> entry.shift().equals("早班")).toList();
        assertEquals("第一優先", early.getFirst().employeeName());
        assertEquals("第二優先", early.get(1).employeeName());
    }

    @Test
    void priorityEmployeesCannotExceedTheRequiredHeadcount() {
        when(priorities.findPrioritizedNames()).thenReturn(Set.of("第一優先", "第二優先", "第三優先"));
        when(priorities.findPriorityRanks()).thenReturn(Map.of("第一優先", 1, "第二優先", 2, "第三優先", 3));
        var result = generate(List.of(
                day(date, "第一優先", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "第二優先", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "第三優先", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00"))), date);
        var early = assigned(result).stream().filter(entry -> entry.shift().equals("早班")
                && entry.jobRole().equals("內場")).toList();
        assertEquals(2, early.size());
        assertTrue(early.stream().noneMatch(entry -> entry.employeeName().equals("第三優先")));
    }

    @Test
    void unassignedDualRolePriorityFillsTheRoleWithRemainingCapacity() {
        when(priorities.findPrioritizedNames()).thenReturn(Set.of("內場一", "內場二", "內外場優先"));
        when(priorities.findPriorityRanks()).thenReturn(Map.of("內場一", 1, "內場二", 2, "內外場優先", 3));
        var result = generate(List.of(
                day(date, "內場一", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "內場二", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "內外場優先", "內外場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00"))), date);
        assertTrue(assigned(result).stream()
                .anyMatch(entry -> entry.employeeName().equals("內外場優先") && entry.jobRole().equals("外場")));
    }

    @Test
    void extraDualRolePriorityIsSkippedWhenBothRolesAreFull() {
        when(priorities.findPrioritizedNames()).thenReturn(Set.of(
                "內場一", "內場二", "外場一", "外場二", "內外場多餘"));
        when(priorities.findPriorityRanks()).thenReturn(Map.of(
                "內場一", 1, "內場二", 2, "外場一", 3, "外場二", 4, "內外場多餘", 5));
        var result = assertDoesNotThrow(() -> generate(List.of(
                day(date, "內場一", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "內場二", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "外場一", "外場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "外場二", "外場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "內外場多餘", "內外場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00"))), date));
        assertTrue(assigned(result).stream().noneMatch(entry -> entry.employeeName().equals("內外場多餘")));
    }

    @Test
    void missingDateIsTreatedAsOffAndNotScheduledForPriorityEmployee() {
        var records = List.of(day(date, "優先員工", "外場", AvailabilityStatus.AVAILABLE,
                false, false, slot("11:00", "15:00")));
        var result = generate(records, date.plusDays(1));
        var sameDay = assigned(result).stream().filter(e -> e.date().equals(date)).toList();
        var nextDay = assigned(result).stream().filter(e -> e.date().equals(date.plusDays(1))).toList();
        assertEquals(1, sameDay.size());
        assertEquals("早班", sameDay.getFirst().shift());
        assertTrue(nextDay.isEmpty(), "Unreported dates must be treated as off");
        assertEquals(1, records.getFirst().slots().size());
        verify(availability, never()).save(any());
    }

    @Test
    void fullDayAndShiftRestFlagsAreRespected() {
        var result = generate(List.of(
                day(date, "優先員工", "內場", AvailabilityStatus.UNAVAILABLE, false, false),
                day(date.plusDays(1), "優先員工", "內場", AvailabilityStatus.AVAILABLE, true, false, slot("17:00", "21:00")),
                day(date.plusDays(2), "優先員工", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00"))
        ), date.plusDays(2));
        assertTrue(assigned(result).stream().noneMatch(e -> e.date().equals(date)));
        assertTrue(assigned(result).stream().noneMatch(e -> e.date().equals(date.plusDays(1)) && e.shift().equals("早班")));
        assertTrue(assigned(result).stream().noneMatch(e -> e.date().equals(date.plusDays(2)) && !e.shift().equals("早班")));
        assertEquals(2, assigned(result).size());
    }

    @Test
    void onePriorityWorkerCannotFillMultipleHeadcountSlotsInTheSameShift() {
        var result = generate(List.of(day(date, "優先員工", "內場", AvailabilityStatus.AVAILABLE,
                false, false, slot("11:00", "00:00"))), date);
        assertEquals(2, result.assignedRequiredSlots());
        assertEquals(2, assigned(result).size());
        assertEquals(10, result.requiredSlots());
        assertEquals(8, result.missingRequiredSlots());
    }

    @Test
    void nonPriorityWorkersKeepTheFixedSlotRules() {
        var result = generate(List.of(day(date, "一般員工", "內場", AvailabilityStatus.AVAILABLE,
                false, false, slot("18:30", "22:00"))), date);
        assertTrue(assigned(result).isEmpty());
    }

    @Test
    void normalWorkerKeepsTheFullReportedTimeWhenItCoversAStandardSlot() {
        var result = generate(List.of(day(date, "一般員工", "內場", AvailabilityStatus.AVAILABLE,
                true, false, slot("18:00", "00:00"))), date);
        assertTrue(assigned(result).stream().anyMatch(e -> e.shift().equals("晚班")
                && e.start().equals("18:00") && e.end().equals("00:00")));
    }

    @Test
    void normalWorkerKeepsAReportedMidnightEndInsteadOfClippingToTen() {
        var result = generate(List.of(day(date, "一般員工", "內場", AvailabilityStatus.AVAILABLE,
                true, false, slot("17:00", "00:00"))), date);
        assertTrue(assigned(result).stream().anyMatch(e -> e.shift().equals("晚班")
                && e.start().equals("17:00") && e.end().equals("00:00")));
    }

    @Test
    void normalWorkersFillRemainingHeadcountAfterPriorityWorkers() {
        var result = generate(List.of(
                day(date, "優先員工", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00")),
                day(date, "一般員工", "內場", AvailabilityStatus.AVAILABLE, false, true, slot("11:00", "15:00"))
        ), date);
        assertEquals(2, result.assignedRequiredSlots());
        assertEquals(2, assigned(result).size());
    }

    @Test
    void weekendDualRolePriorityHasNoOverlapsOrDoubleRoleAssignments() {
        var saturday = LocalDate.of(2026, 11, 21);
        when(availability.findBetween(any(), any())).thenReturn(List.of(day(saturday, "優先員工", "內外場",
                AvailabilityStatus.AVAILABLE, false, false, slot("11:00", "00:00"))));
        var shifts = assigned(service.generate(saturday, saturday));
        assertEquals(2, shifts.size());
        var early = shifts.stream().filter(e -> e.shift().equals("早班")).findFirst().orElseThrow();
        var evening = shifts.stream().filter(e -> e.shift().equals("晚班")).findFirst().orElseThrow();
        assertTrue(early.end().compareTo(evening.start()) <= 0);
    }

    @Test
    void dualRolePriorityCanBeDirectedToTheChosenRole() {
        when(priorities.findPriorityRole("優先員工")).thenReturn("外場");
        var result = generate(List.of(day(date, "優先員工", "內外場", AvailabilityStatus.AVAILABLE,
                false, true, slot("11:00", "15:00"))), date);
        assertTrue(assigned(result).stream().allMatch(entry -> entry.jobRole().equals("外場")));
    }

    @Test
    void invalidPriorityRoleFallsBackToTheReportedRole() {
        when(priorities.findPriorityRole("優先員工")).thenReturn("外場");
        var result = generate(List.of(day(date, "優先員工", "內場", AvailabilityStatus.AVAILABLE,
                false, true, slot("11:00", "15:00"))), date);
        assertTrue(assigned(result).stream().allMatch(entry -> entry.jobRole().equals("內場")));
    }

    @Test
    void fragmentedReportedTimeIsPreservedInBothScheduleAndExcel() throws Exception {
        var records = List.of(day(date, "優先員工", "內場", AvailabilityStatus.AVAILABLE,
                true, false, slot("18:00", "19:00"), slot("20:00", "22:00")));
        var result = generate(records, date);
        assertEquals(2, assigned(result).size());
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(
                new RosterScheduleExcelExporter().create(result, records, date, date)))) {
            var sheet = workbook.getSheet("內場");
            boolean found = false;
            for (var row : sheet) for (var cell : row) {
                if (cell.toString().equals("18-19；20-22")) found = true;
            }
            assertTrue(found, "Excel must show every time segment, not just the last one");
        }
    }

    @Test
    void rejectsDateRangesLongerThanMaxAllowedDays() {
        var exception = assertThrows(IllegalArgumentException.class,
                () -> service.generate(date, date.plusDays(RosterScheduleService.MAX_RANGE_DAYS)));
        assertTrue(exception.getMessage().contains(String.valueOf(RosterScheduleService.MAX_RANGE_DAYS)));
    }

    @Test
    void specialDatesControlHolidayClosedAndWeekdayShiftRules() {
        var specialDates = mock(SpecialDateService.class);
        var specialService = new RosterScheduleService(availability, priorities, null, specialDates);
        var mondayHoliday = LocalDate.of(2026, 11, 16);
        var tuesdayClosed = LocalDate.of(2026, 11, 17);
        var saturdayMakeUp = LocalDate.of(2026, 11, 21);

        when(specialDates.resolveDayModes(any(), any(), any())).thenReturn(Map.of(
                mondayHoliday, "HOLIDAY",
                tuesdayClosed, "CLOSED",
                saturdayMakeUp, "WEEKDAY"
        ));
        when(availability.findBetween(any(), any())).thenReturn(List.of());

        var holidayRes = specialService.generate(mondayHoliday, mondayHoliday);
        assertEquals(16, holidayRes.requiredSlots(), "Monday marked HOLIDAY should use weekend headcount (16)");

        var closedRes = specialService.generate(tuesdayClosed, tuesdayClosed);
        assertEquals(0, closedRes.requiredSlots(), "CLOSED day should require 0 slots");
        assertTrue(closedRes.entries().isEmpty());

        var makeUpRes = specialService.generate(saturdayMakeUp, saturdayMakeUp);
        assertEquals(10, makeUpRes.requiredSlots(), "Saturday marked WEEKDAY should use weekday headcount (10)");
    }
}
