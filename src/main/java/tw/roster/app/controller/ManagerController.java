package tw.roster.app.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.RosterScheduleDtos;
import tw.roster.app.export.AvailabilityExcelExporter;
import tw.roster.app.export.RosterScheduleExcelExporter;
import tw.roster.app.service.AvailabilityService;
import tw.roster.app.service.EmployeePriorityService;
import tw.roster.app.service.RosterScheduleService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashSet;

@RestController
@RequestMapping("/api/manager")
public class ManagerController {
    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final AvailabilityService service;
    private final AvailabilityExcelExporter excelExporter;
    private final EmployeePriorityService priorityService;
    private final RosterScheduleService scheduleService;
    private final RosterScheduleExcelExporter scheduleExcelExporter;

    public ManagerController(AvailabilityService service, AvailabilityExcelExporter excelExporter,
                             EmployeePriorityService priorityService, RosterScheduleService scheduleService,
                             RosterScheduleExcelExporter scheduleExcelExporter) {
        this.service = service;
        this.excelExporter = excelExporter;
        this.priorityService = priorityService;
        this.scheduleService = scheduleService;
        this.scheduleExcelExporter = scheduleExcelExporter;
    }

    @GetMapping("/availability")
    public List<AvailabilityDtos.DayResponse> availability(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        validateRange(from, to);
        return service.findBetween(from, to);
    }

    @GetMapping("/employees")
    public List<EmployeeListItem> employees(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        validateRange(from, to);
        Set<String> prioritized = priorityService.findPrioritizedNames();
        Set<String> names = new LinkedHashSet<>();
        service.findBetween(from, to).forEach(day -> names.add(day.employeeName()));
        return names.stream().sorted(String.CASE_INSENSITIVE_ORDER)
                .map(name -> new EmployeeListItem(name, prioritized.contains(name))).toList();
    }

    @PutMapping("/priority")
    public ResponseEntity<Void> setPriority(@RequestBody PriorityUpdate request) {
        priorityService.setPriority(request.employeeName(), request.prioritized());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/schedule")
    public RosterScheduleDtos.ScheduleResponse schedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return scheduleService.generate(from, to);
    }

    @GetMapping("/schedule.xlsx")
    public ResponseEntity<byte[]> exportSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        RosterScheduleDtos.ScheduleResponse schedule = scheduleService.generate(from, to);
        byte[] workbook = scheduleExcelExporter.create(schedule, service.findBetween(from, to), from, to);
        String filename = "自動排班草案-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(workbook);
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        validateRange(from, to);
        byte[] workbook = excelExporter.create(service.findBetween(from, to), from, to);
        String filename = "排班可排時段-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(workbook);
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
    }

    public record EmployeeListItem(String name, boolean priority) { }

    public record PriorityUpdate(String employeeName, boolean prioritized) { }
}
