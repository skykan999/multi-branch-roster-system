package tw.roster.app.export;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import tw.roster.app.domain.AvailabilityStatus;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.RosterScheduleDtos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Comparator;

@Component
public class RosterScheduleExcelExporter {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日");
    private static final String WEEKDAYS = "一二三四五六日";
    private static final List<String> ROLES = List.of("內場", "外場");

    public byte[] create(RosterScheduleDtos.ScheduleResponse schedule,
                         List<AvailabilityDtos.DayResponse> availability,
                         LocalDate from, LocalDate to) {
        return create(schedule, availability, from, to, true, true);
    }

    public byte[] create(RosterScheduleDtos.ScheduleResponse schedule,
                         List<AvailabilityDtos.DayResponse> availability,
                         LocalDate from, LocalDate to, boolean markPriority) {
        return create(schedule, availability, from, to, markPriority, true);
    }

    public byte[] create(RosterScheduleDtos.ScheduleResponse schedule,
                         List<AvailabilityDtos.DayResponse> availability,
                         LocalDate from, LocalDate to, boolean markPriority, boolean showRest) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            boolean colored = markPriority || !showRest;
            IndexedColors headerFill = colored ? IndexedColors.DARK_GREEN : null;
            IndexedColors weekdayFill = colored ? IndexedColors.GREY_25_PERCENT : null;
            IndexedColors weekendFill = colored ? IndexedColors.LIGHT_YELLOW : null;
            IndexedColors headerText = colored ? IndexedColors.WHITE : IndexedColors.BLACK;
            CellStyle header = style(workbook, headerFill, true, headerText);
            CellStyle weekday = style(workbook, weekdayFill, true, IndexedColors.BLACK);
            CellStyle weekendHeader = style(workbook, weekendFill, true, IndexedColors.BLACK);
            CellStyle body = style(workbook, null, false, IndexedColors.BLACK);
            CellStyle weekendBody = style(workbook, weekendFill, false, IndexedColors.BLACK);
            CellStyle rest = style(workbook, markPriority ? IndexedColors.GREY_25_PERCENT : null, true,
                    markPriority ? IndexedColors.DARK_RED : IndexedColors.BLACK);
            CellStyle priorityName = style(workbook, markPriority ? IndexedColors.LIGHT_GREEN : null, true,
                    markPriority ? IndexedColors.DARK_GREEN : IndexedColors.BLACK);
            CellStyle dualRoleMarker = colored
                    ? rgbStyle(workbook, new byte[]{(byte) 0xDC, (byte) 0xEE, (byte) 0xFF}, true,
                            new byte[]{(byte) 0x0C, (byte) 0x4A, (byte) 0x6E})
                    : style(workbook, null, true, IndexedColors.BLACK);

            Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> availabilityByDate = indexAvailability(availability);
            Map<AssignmentKey, List<RosterScheduleDtos.Entry>> assignments = indexAssignments(schedule.entries());
            Map<PersonShiftKey, List<RosterScheduleDtos.Entry>> assignmentsByPersonShift = indexAssignmentsByPersonShift(schedule.entries());
            List<LocalDate> dates = from.datesUntil(to.plusDays(1)).toList();
            for (String role : ROLES) {
                createRoleSheet(workbook, role, dates, schedule.employees(), availabilityByDate, assignments,
                        assignmentsByPersonShift, header, weekday, weekendHeader, body, weekendBody, rest,
                        priorityName, dualRoleMarker, markPriority, showRest);
            }
            if (showRest) {
                createShortageSheet(workbook, schedule);
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("產生自動排班 Excel 失敗", exception);
        }
    }

    private void createRoleSheet(XSSFWorkbook workbook, String role, List<LocalDate> dates,
                                 List<RosterScheduleDtos.Employee> employees,
                                 Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> availability,
                                 Map<AssignmentKey, List<RosterScheduleDtos.Entry>> assignments,
                                 Map<PersonShiftKey, List<RosterScheduleDtos.Entry>> assignmentsByPersonShift,
                                 CellStyle header, CellStyle weekday, CellStyle weekendHeader,
                                 CellStyle body, CellStyle weekendBody,
                                 CellStyle rest, CellStyle priorityName, CellStyle dualRoleMarker,
                                 boolean markPriority, boolean showRest) {
        Sheet sheet = workbook.createSheet(role);
        Map<String, RosterScheduleDtos.Employee> staffByName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        employees.stream()
                .filter(employee -> role.equals(employee.jobRole()) || "內外場".equals(employee.jobRole()))
                .forEach(employee -> staffByName.putIfAbsent(employee.name(), employee));
        List<RosterScheduleDtos.Employee> staff = List.copyOf(staffByName.values());
        int earlyEnd = writeShiftSection(sheet, 0, "早班", "EARLY", role, dates, staff,
                availability, assignments, assignmentsByPersonShift, header, weekday, weekendHeader, body,
                weekendBody, rest, priorityName, dualRoleMarker, markPriority, showRest);
        writeShiftSection(sheet, earlyEnd + 1, "晚班", "EVENING", role, dates, staff,
                availability, assignments, assignmentsByPersonShift, header, weekday, weekendHeader, body,
                weekendBody, rest, priorityName, dualRoleMarker, markPriority, showRest);

        sheet.setColumnWidth(0, 6 * 256);
        sheet.setColumnWidth(1, 11 * 256);
        for (int i = 0; i < dates.size(); i++) sheet.setColumnWidth(i + 2, 12 * 256);
        sheet.getPrintSetup().setLandscape(true);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);
        sheet.setFitToPage(true);
        sheet.setAutobreaks(true);
    }

    private int writeShiftSection(Sheet sheet, int startRow, String sectionLabel, String shift,
                                  String role, List<LocalDate> dates,
                                  List<RosterScheduleDtos.Employee> staff,
                                  Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> availability,
                                  Map<AssignmentKey, List<RosterScheduleDtos.Entry>> assignments,
                                  Map<PersonShiftKey, List<RosterScheduleDtos.Entry>> assignmentsByPersonShift,
                                  CellStyle header, CellStyle weekday, CellStyle weekendHeader,
                                  CellStyle body, CellStyle weekendBody,
                                  CellStyle rest, CellStyle priorityName, CellStyle dualRoleMarker,
                                  boolean markPriority, boolean showRest) {
        List<RosterScheduleDtos.Employee> visibleStaff = staff.stream()
                .filter(employee -> dates.stream().anyMatch(date -> {
                    List<RosterScheduleDtos.Entry> assigned = assignments.get(
                            new AssignmentKey(date, role, employee.name(), shift));
                    List<RosterScheduleDtos.Entry> actual = assignmentsByPersonShift.get(
                            new PersonShiftKey(date, employee.name(), shift));
                    AvailabilityDtos.DayResponse day = availability.getOrDefault(date, Map.of()).get(employee.name());
                    return (assigned != null && !assigned.isEmpty())
                            || (actual != null && !actual.isEmpty())
                            || (showRest && !isRest(day, shift));
                }))
                .sorted(Comparator
                        .comparingInt((RosterScheduleDtos.Employee employee) -> closingRank(employee, shift, assignmentsByPersonShift))
                        .thenComparing(RosterScheduleDtos.Employee::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        int staffCount = Math.max(1, visibleStaff.size());
        int firstStaffRow = startRow + 2;
        int lastRow = firstStaffRow + staffCount - 1;
        sheet.addMergedRegion(new CellRangeAddress(startRow, lastRow, 0, 0));
        Row dateRow = sheet.createRow(startRow);
        Row weekdayRow = sheet.createRow(startRow + 1);
        set(dateRow, 0, sectionLabel, header);

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            int column = i + 2;
            boolean weekend = isWeekend(date);
            set(dateRow, column, date.format(DATE), weekend ? weekendHeader : header);
            set(weekdayRow, column, String.valueOf(WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1)),
                    weekend ? weekendHeader : weekday);
        }

        if (visibleStaff.isEmpty()) {
            Row empty = sheet.createRow(firstStaffRow);
            set(empty, 1, "此職務尚無員工資料", body);
            return lastRow;
        }

        for (int i = 0; i < visibleStaff.size(); i++) {
            RosterScheduleDtos.Employee employee = visibleStaff.get(i);
            Row row = sheet.createRow(firstStaffRow + i);
            set(row, 1, employee.name() + (markPriority && employee.priority() ? " ★" : ""),
                    markPriority && employee.priority() ? priorityName : body);
            for (int j = 0; j < dates.size(); j++) {
                LocalDate date = dates.get(j);
                boolean weekend = isWeekend(date);
                AvailabilityDtos.DayResponse day = availability.getOrDefault(date, Map.of()).get(employee.name());
                List<RosterScheduleDtos.Entry> assigned = assignments.get(new AssignmentKey(date, role, employee.name(), shift));
                List<RosterScheduleDtos.Entry> actual = assignmentsByPersonShift.get(new PersonShiftKey(date, employee.name(), shift));
                String value;
                CellStyle cellStyle = weekend ? weekendBody : body;
                if (assigned != null && !assigned.isEmpty()) {
                    value = assigned.stream()
                            .map(entry -> (entry.supportBranch() != null && !entry.supportBranch().isBlank())
                                    ? entry.supportBranch().trim()
                                    : compact(entry.start()) + "-" + compact(entry.end()))
                            .collect(Collectors.joining("；"));
                } else if ("內外場".equals(employee.jobRole()) && actual != null && !actual.isEmpty()) {
                    value = actual.get(0).jobRole();
                    cellStyle = dualRoleMarker;
                } else if (showRest && isRest(day, shift)) {
                    value = "休";
                    cellStyle = rest;
                } else {
                    value = "";
                }
                set(row, j + 2, value, cellStyle);
            }
        }
        return lastRow;
    }

    private void createShortageSheet(XSSFWorkbook workbook, RosterScheduleDtos.ScheduleResponse schedule) {
        Sheet sheet = workbook.createSheet("人力缺額");
        CellStyle header = style(workbook, IndexedColors.DARK_GREEN, true, IndexedColors.WHITE);
        CellStyle missing = style(workbook, IndexedColors.ROSE, true, IndexedColors.DARK_RED);
        CellStyle optional = style(workbook, IndexedColors.LIGHT_YELLOW, false, IndexedColors.BLACK);
        String[] headers = {"日期", "班別", "職務", "需求時段", "狀態"};
        Row heading = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) set(heading, i, headers[i], header);
        int rowIndex = 1;
        for (RosterScheduleDtos.Entry entry : schedule.entries()) {
            if (entry.assigned()) continue;
            Row row = sheet.createRow(rowIndex++);
            CellStyle style = entry.required() ? missing : optional;
            set(row, 0, entry.date().format(DateTimeFormatter.ISO_LOCAL_DATE), style);
            set(row, 1, entry.shift(), style);
            set(row, 2, entry.jobRole(), style);
            set(row, 3, compact(entry.start()) + "-" + compact(entry.end()), style);
            set(row, 4, entry.required() ? "缺人" : "可增打烊", style);
        }
        if (rowIndex == 1) set(sheet.createRow(rowIndex), 0, "必要班位均已安排；無法配對的選配打烊班不列缺額。", null);
        int[] widths = {16, 14, 12, 18, 22};
        for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
        if (rowIndex > 1) sheet.setAutoFilter(new CellRangeAddress(0, rowIndex - 1, 0, headers.length - 1));
    }

    private Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> indexAvailability(
            List<AvailabilityDtos.DayResponse> availability) {
        Map<LocalDate, Map<String, AvailabilityDtos.DayResponse>> result = new HashMap<>();
        for (AvailabilityDtos.DayResponse day : availability) {
            result.computeIfAbsent(day.date(), ignored -> new HashMap<>())
                    .put(day.employeeName(), day);
        }
        return result;
    }

    private Map<AssignmentKey, List<RosterScheduleDtos.Entry>> indexAssignments(
            List<RosterScheduleDtos.Entry> entries) {
        Map<AssignmentKey, List<RosterScheduleDtos.Entry>> result = new HashMap<>();
        for (RosterScheduleDtos.Entry entry : entries) {
            if (entry.assigned()) {
                String shift = entry.shift().equals("早班") ? "EARLY" : "EVENING";
                result.computeIfAbsent(new AssignmentKey(entry.date(), entry.jobRole(), entry.employeeName(), shift),
                        ignored -> new ArrayList<>()).add(entry);
            }
        }
        return result;
    }

    private Map<PersonShiftKey, List<RosterScheduleDtos.Entry>> indexAssignmentsByPersonShift(
            List<RosterScheduleDtos.Entry> entries) {
        Map<PersonShiftKey, List<RosterScheduleDtos.Entry>> result = new HashMap<>();
        for (RosterScheduleDtos.Entry entry : entries) {
            if (entry.assigned()) {
                String shift = entry.shift().equals("早班") ? "EARLY" : "EVENING";
                result.computeIfAbsent(new PersonShiftKey(entry.date(), entry.employeeName(), shift),
                        ignored -> new ArrayList<>()).add(entry);
            }
        }
        return result;
    }

    private boolean isRest(AvailabilityDtos.DayResponse day, String shift) {
        if (day == null) return true;
        if (day.status() == AvailabilityStatus.UNAVAILABLE) return true;
        return shift.equals("EARLY") ? day.earlyUnavailable() : day.eveningUnavailable();
    }

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek().getValue() >= 6;
    }

    private int closingRank(RosterScheduleDtos.Employee employee, String shift,
                            Map<PersonShiftKey, List<RosterScheduleDtos.Entry>> assignments) {
        return assignments.entrySet().stream()
                .filter(item -> item.getKey().shift().equals(shift)
                        && item.getKey().name().equals(employee.name())
                        && item.getValue().stream().anyMatch(entry -> entry.shift().equals("打烊")))
                .mapToInt(item -> item.getValue().stream()
                        .mapToInt(entry -> "21:00".equals(entry.start()) ? 2 : "20:00".equals(entry.start()) ? 1 : 0)
                        .max().orElse(0))
                .max().orElse(0);
    }

    private String compact(String time) {
        LocalTime value = LocalTime.parse(time);
        if (value.equals(LocalTime.MIDNIGHT)) return "00";
        if (value.getMinute() == 0) return Integer.toString(value.getHour());
        if (value.getMinute() == 30) return value.getHour() + ".5";
        return value.format(DateTimeFormatter.ofPattern("H:mm"));
    }

    private CellStyle style(XSSFWorkbook workbook, IndexedColors fill, boolean bold, IndexedColors color) {
        CellStyle style = workbook.createCellStyle();
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        if (fill != null) {
            style.setFillForegroundColor(fill.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        Font font = workbook.createFont();
        font.setBold(bold);
        font.setColor(color.getIndex());
        style.setFont(font);
        return style;
    }

    private CellStyle rgbStyle(XSSFWorkbook workbook, byte[] fillRgb, boolean bold, byte[] textRgb) {
        XSSFCellStyle style = workbook.createCellStyle();
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setFillForegroundColor(new XSSFColor(fillRgb, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        XSSFFont font = workbook.createFont();
        font.setBold(bold);
        font.setColor(new XSSFColor(textRgb, null));
        style.setFont(font);
        return style;
    }

    private void set(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private record AssignmentKey(LocalDate date, String role, String name, String shift) { }
    private record PersonShiftKey(LocalDate date, String name, String shift) { }
}
