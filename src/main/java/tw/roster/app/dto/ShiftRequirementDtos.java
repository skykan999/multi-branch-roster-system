package tw.roster.app.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public final class ShiftRequirementDtos {
    private ShiftRequirementDtos() {
    }

    public record RuleItem(
            Long id,
            @NotBlank String dayType,
            @NotBlank String shiftLabel,
            @NotBlank String jobRole,
            @NotBlank String start,
            @NotBlank String end,
            String altStart,
            String altEnd,
            @Min(1) @Max(30) int headcount,
            boolean required) {
    }

    public record SaveRequest(@NotEmpty List<@Valid RuleItem> rules) {
    }
}
