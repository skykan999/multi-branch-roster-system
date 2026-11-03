package tw.roster.app.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tw.roster.app.domain.AvailabilityStatus;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class AvailabilityDtos {
    private AvailabilityDtos() {
    }

    public record SubmissionRequest(
            @NotBlank String employeeName,
            @NotEmpty List<@Valid DayInput> days) {
    }

    public record DayInput(
            @NotNull LocalDate date,
            @NotBlank @Pattern(regexp = "外場|內場|內外場|打烊") String jobRole,
            @NotNull AvailabilityStatus status,
            @NotNull List<@Valid SlotInput> slots,
            boolean earlyUnavailable,
            boolean eveningUnavailable) {
    }

    public record SlotInput(
            @NotNull LocalTime start,
            @NotNull LocalTime end) {
    }

    public record SlotResponse(String start, String end) {
    }

    public record DayResponse(
            Long id,
            String employeeName,
            String jobRole,
            LocalDate date,
            AvailabilityStatus status,
            List<SlotResponse> slots,
            boolean earlyUnavailable,
            boolean eveningUnavailable) {
    }

    public record SubmissionResponse(int savedDays) {
    }
}
