package tw.roster.app.dto;

import java.time.LocalDate;
import java.util.List;

public final class RosterScheduleDtos {
    private RosterScheduleDtos() { }

    public record ScheduleResponse(int requiredSlots, int assignedRequiredSlots,
                                   int missingRequiredSlots, List<Entry> entries, List<Employee> employees) { }

    public record Employee(String name, String jobRole, boolean priority) { }

    public record Entry(LocalDate date, String shift, String jobRole, String start, String end,
                        String employeeName, boolean priority, boolean required, boolean assigned,
                        String supportBranch) {
        public Entry(LocalDate date, String shift, String jobRole, String start, String end,
                     String employeeName, boolean priority, boolean required, boolean assigned) {
            this(date, shift, jobRole, start, end, employeeName, priority, required, assigned, null);
        }
    }
}
