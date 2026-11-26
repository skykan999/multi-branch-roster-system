package tw.roster.app.service;

import org.junit.jupiter.api.Test;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.domain.ShiftRequirement;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.ShiftRequirementDtos;
import tw.roster.app.repository.ShiftRequirementRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShiftRequirementServiceTest {
    private final ShiftRequirementRepository repository = mock(ShiftRequirementRepository.class);
    private final ShiftRequirementService service = new ShiftRequirementService(repository);

    @Test
    void returnsDefaultRulesWhenDatabaseIsEmpty() {
        when(repository.findAllByOrderByDayTypeAscJobRoleAscSortOrderAscIdAsc()).thenReturn(List.of());
        var rules = service.findAll();
        assertEquals(26, rules.size());
    }

    @Test
    void replacesRulesAndValidatesFields() {
        when(repository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        var saved = service.replaceAll(List.of(
                new ShiftRequirementDtos.RuleItem(null, "WEEKDAY", "早班", "內場",
                        "10:30", "14:30", null, null, 3, true)));
        assertEquals(1, saved.size());
        assertEquals(3, saved.getFirst().headcount());
        assertEquals("10:30", saved.getFirst().start());
    }

    @Test
    void rejectsInvalidHeadcountOrIdenticalTimes() {
        assertThrows(IllegalArgumentException.class, () -> service.replaceAll(List.of(
                new ShiftRequirementDtos.RuleItem(null, "WEEKDAY", "早班", "內場",
                        "11:00", "11:00", null, null, 1, true))));
        assertThrows(IllegalArgumentException.class, () -> service.replaceAll(List.of(
                new ShiftRequirementDtos.RuleItem(null, "WEEKDAY", "早班", "內場",
                        "11:00", "15:00", null, null, 0, true))));
    }

    @Test
    void schedulerUsesCustomConfiguredHeadcountAndTime() {
        var availability = mock(AvailabilityService.class);
        var priorities = mock(EmployeePriorityService.class);
        var reqService = mock(ShiftRequirementService.class);
        var date = LocalDate.of(2026, 11, 16); // Monday (weekday)
        when(reqService.findForDay(false)).thenReturn(List.of(
                new ShiftRequirement("WEEKDAY", "早班", "內場",
                        LocalTime.of(10, 0), LocalTime.of(14, 0), null, null, 3, true, 1)));
        when(priorities.findPrioritizedNames()).thenReturn(Set.of());
        when(availability.findBetween(date, date)).thenReturn(List.of(
                new AvailabilityDtos.DayResponse(1L, "員工甲", "內場", date, AvailabilityStatus.AVAILABLE,
                        List.of(new AvailabilityDtos.SlotResponse("10:00", "14:00")), false, true)));

        var scheduler = new RosterScheduleService(availability, priorities, reqService);
        var result = scheduler.generate(date, date);
        assertEquals(3, result.requiredSlots());
        assertEquals(1, result.assignedRequiredSlots());
        assertEquals(2, result.missingRequiredSlots());
    }
}
