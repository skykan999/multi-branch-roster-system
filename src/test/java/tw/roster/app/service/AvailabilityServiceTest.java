package tw.roster.app.service;

import org.junit.jupiter.api.Test;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.repository.AvailabilityDayRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvailabilityServiceTest {
    private final AvailabilityDayRepository repository = mock(AvailabilityDayRepository.class);
    private final AvailabilityService service = new AvailabilityService(repository);
    private final LocalDate date = LocalDate.of(2026, 11, 16);

    @Test
    void rejectsSlotWithIdenticalStartAndEnd() {
        var request = new AvailabilityDtos.SubmissionRequest("測試員", List.of(
                new AvailabilityDtos.DayInput(date, "外場", AvailabilityStatus.AVAILABLE,
                        List.of(new AvailabilityDtos.SlotInput(LocalTime.of(11, 0), LocalTime.of(11, 0))),
                        false, false)));
        assertThrows(IllegalArgumentException.class, () -> service.save(request));
    }

    @Test
    void rejectsOverlappingSlotsOnSameDay() {
        var request = new AvailabilityDtos.SubmissionRequest("測試員", List.of(
                new AvailabilityDtos.DayInput(date, "外場", AvailabilityStatus.AVAILABLE,
                        List.of(
                                new AvailabilityDtos.SlotInput(LocalTime.of(11, 0), LocalTime.of(15, 0)),
                                new AvailabilityDtos.SlotInput(LocalTime.of(14, 30), LocalTime.of(18, 0))),
                        false, false)));
        assertThrows(IllegalArgumentException.class, () -> service.save(request));
    }

    @Test
    void acceptsAdjacentSlotsIncludingMidnightEnd() {
        when(repository.findByEmployeeNameAndWorkDate("測試員", date)).thenReturn(Optional.empty());
        var request = new AvailabilityDtos.SubmissionRequest("測試員", List.of(
                new AvailabilityDtos.DayInput(date, "外場", AvailabilityStatus.AVAILABLE,
                        List.of(
                                new AvailabilityDtos.SlotInput(LocalTime.of(11, 0), LocalTime.of(15, 0)),
                                new AvailabilityDtos.SlotInput(LocalTime.of(15, 0), LocalTime.of(0, 0))),
                        false, false)));
        assertEquals(1, service.save(request));
        verify(repository).save(any());
    }

    @Test
    void returnsLatestSubmissionBatchForEmployee() {
        var ts = java.time.LocalDateTime.of(2026, 11, 26, 15, 0, 0);
        var d1 = new tw.roster.app.domain.AvailabilityDay(1L, "林小美", "外場", date,
                AvailabilityStatus.AVAILABLE, false, true, ts);
        d1.replaceSlots(List.of(new tw.roster.app.domain.AvailabilitySlot(1, LocalTime.of(11, 0), LocalTime.of(15, 0))));
        var d2 = new tw.roster.app.domain.AvailabilityDay(1L, "林小美", "外場", date.plusDays(1),
                AvailabilityStatus.UNAVAILABLE, false, false, ts);

        when(repository.findTopByEmployeeNameOrderByUpdatedAtDesc("林小美")).thenReturn(Optional.of(d2));
        when(repository.findAllByEmployeeNameAndUpdatedAtGreaterThanEqualOrderByWorkDateAsc("林小美", ts.minusSeconds(5)))
                .thenReturn(List.of(d1, d2));

        var latest = service.findLatestSubmissionForEmployee("林小美");
        assertEquals(ts.toString(), latest.submittedAt());
        assertEquals(2, latest.days().size());
        assertEquals(date, latest.days().get(0).date());
        assertEquals(AvailabilityStatus.UNAVAILABLE, latest.days().get(1).status());
    }
}
