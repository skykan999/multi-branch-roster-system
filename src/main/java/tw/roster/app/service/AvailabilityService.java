package tw.roster.app.service;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
import tw.roster.app.domain.AvailabilityDay;
import tw.roster.app.domain.AvailabilitySlot;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.repository.AvailabilityDayRepository;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

@Service
public class AvailabilityService {
    private final AvailabilityDayRepository repository;

    public AvailabilityService(AvailabilityDayRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public int save(AvailabilityDtos.SubmissionRequest request) {
        String employeeName = request.employeeName().trim();
        Set<java.time.LocalDate> submittedDates = new HashSet<>();
        for (AvailabilityDtos.DayInput input : request.days()) {
            if (!submittedDates.add(input.date())) {
                throw new IllegalArgumentException("同一份回報不可重複選擇相同日期");
            }
            if (input.status() == AvailabilityStatus.AVAILABLE
                    && (input.slots() == null || input.slots().isEmpty())
                    && !(input.earlyUnavailable() && input.eveningUnavailable())) {
                throw new IllegalArgumentException("可上班日期至少需要填一段時間");
            }
            if (input.status() == AvailabilityStatus.UNAVAILABLE
                    && input.slots() != null && !input.slots().isEmpty()) {
                throw new IllegalArgumentException("無法上班的日期不可包含時段");
            }
            AvailabilityDay day = repository.findByEmployeeNameAndWorkDate(employeeName, input.date())
                    .orElseGet(() -> new AvailabilityDay(employeeName, input.jobRole(), input.date(),
                            input.status(), input.earlyUnavailable(), input.eveningUnavailable(), LocalDateTime.now()));
            day.update(input.jobRole(), input.status(), input.earlyUnavailable(), input.eveningUnavailable(), LocalDateTime.now());
            List<AvailabilityDtos.SlotInput> slots = input.status() == AvailabilityStatus.AVAILABLE
                    ? input.slots() : List.of();
            List<AvailabilitySlot> replacementSlots = IntStream.range(0, slots.size())
                    .mapToObj(i -> new AvailabilitySlot(i + 1, slots.get(i).start(), slots.get(i).end()))
                    .toList();
            day.replaceSlots(replacementSlots);
            repository.save(day);
        }
        return request.days().size();
    }

    @Transactional
    public List<AvailabilityDtos.DayResponse> findBetween(java.time.LocalDate from, java.time.LocalDate to) {
        return repository.findAllByWorkDateBetweenOrderByWorkDateAscEmployeeNameAsc(from, to)
                .stream().map(day -> new AvailabilityDtos.DayResponse(
                        day.getId(), day.getEmployeeName(), day.getJobRole(), day.getWorkDate(), day.getStatus(),
                        day.getSlots().stream().map(slot -> new AvailabilityDtos.SlotResponse(
                                slot.getStartTime().toString(), slot.getEndTime().toString())).toList(),
                        day.isEarlyUnavailable(), day.isEveningUnavailable()))
                .toList();
    }
}
