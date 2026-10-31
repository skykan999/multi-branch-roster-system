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
import java.util.List;
import java.util.Map;

@Component
public class RosterScheduleExcelExporter {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日");
    private static final String WEEKDAYS = "一二三四五六日";
    private static final List<String> ROLES = List.of("內場", "外場");

    public byte[] create(RosterScheduleDtos.ScheduleResponse schedule,
                         List<AvailabilityDtos.DayResponse> availability,
                         LocalDate from, LocalDate to) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            CellStyle header = style(workbook, IndexedColors.DARK_GREEN, true, IndexedColors.WHITE);
            CellStyle weekday = style(workbook, IndexedColors.GREY_25_PERCENT, true, IndexedColors.BLACK);
            CellStyle weekendHeader = style(workbook, IndexedColors.LIGHT_YELLOW, true, IndexedColors.BLACK);
            CellStyle label = style(workbook, IndexedColors.GREY_25_PERCENT, true, IndexedColors.BLACK);
            CellStyle body = style(workbook, null, false, IndexedColors.BLACK);
            CellStyle weekendBody = style(workbook, IndexedColors.LIGHT_YELLOW, false, IndexedColors.BLACK);
            CellStyle rest = style(workbook, IndexedColors.GREY_25_PERCENT, true, IndexedColors.DARK_RED);
            CellStyle priorityName = style(workbook, IndexedColors.LIGHT_GREEN, true, IndexedColors.DARK_GREEN);

            Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> availabilityByDate = indexAvailability(availability);
            Map<AssignmentKey, RosterScheduleDtos.Entry> assignments = indexAssignments(schedule.entries());
            List<LocalDate> dates = from.datesUntil(to.plusDays(1)).toList();
            for (String role : ROLES) {
                createRoleSheet(workbook, role, dates, schedule.employees(), availabilityByDate, assignments,
                        header, weekday, weekendHeader, label, body, weekendBody, rest, priorityName);
            }
            createShortageSheet(workbook, schedule);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("產生自動排班 Excel 失敗", exception);
        }
    }

    private void createRoleSheet(XSSFWorkbook workbook, String role, List<LocalDate> dates,
                                 List<RosterScheduleDtos.Employee> employees,
                                 Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> availability,
                                 Map<AssignmentKey, RosterScheduleDtos.Entry> assignments,
                                 CellStyle header, CellStyle weekday, CellStyle weekendHeader,
                                 CellStyle label, CellStyle body, CellStyle weekendBody,
                                 CellStyle rest, CellStyle priorityName) {
        Sheet sheet = workbook.createSheet(role);
        List<RosterScheduleDtos.Employee> staff = employees.stream()
                .filter(employee -> role.equals(employee.jobRole()))
                .sorted((left, right) -> left.name().compareToIgnoreCase(right.name())).toList();
        int earlyEnd = writeShiftSection(sheet, 0, "早班", "EARLY", role, dates, staff,
                availability, assignments, header, weekday, weekendHeader, label, body, weekendBody, rest,
                priorityName);
        writeShiftSection(sheet, earlyEnd + 1, "晚班", "EVENING", role, dates, staff,
                availability, assignments, header, weekday, weekendHeader, label, body, weekendBody, rest,
                priorityName);

        sheet.setColumnWidth(0, 10 * 256);
        sheet.setColumnWidth(1, 18 * 256);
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
                                  Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> availability,
                                  Map<AssignmentKey, RosterScheduleDtos.Entry> assignments,
                                  CellStyle header, CellStyle weekday, CellStyle weekendHeader,
                                  CellStyle label, CellStyle body, CellStyle weekendBody,
                                  CellStyle rest, CellStyle priorityName) {
        int staffCount = Math.max(1, staff.size());
        int lastRow = startRow + 2 + staffCount;
        sheet.addMergedRegion(new CellRangeAddress(startRow, lastRow, 0, 0));
        Row dateRow = sheet.createRow(startRow);
        Row weekdayRow = sheet.createRow(startRow + 1);
        Row hoursRow = sheet.createRow(startRow + 2);
        set(dateRow, 0, sectionLabel, header);
        set(hoursRow, 0, "營業時段", label);

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            int column = i + 2;
            boolean weekend = isWeekend(date);
            set(dateRow, column, date.format(DATE), weekend ? weekendHeader : header);
            set(weekdayRow, column, String.valueOf(WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1)),
                    weekend ? weekendHeader : weekday);
            set(hoursRow, column, businessHours(date, shift), weekend ? weekendBody : body);
        }

        if (staff.isEmpty()) {
            Row empty = sheet.createRow(startRow + 3);
            set(empty, 1, "此職務尚無員工資料", body);
            return lastRow;
        }

        for (int i = 0; i < staff.size(); i++) {
            RosterScheduleDtos.Employee employee = staff.get(i);
            Row row = sheet.createRow(startRow + 3 + i);
            set(row, 1, employee.name() + (employee.priority() ? " ★" : ""),
                    employee.priority() ? priorityName : body);
            StaffKey staffKey = new StaffKey(employee.name(), role);
            for (int j = 0; j < dates.size(); j++) {
                LocalDate date = dates.get(j);
                boolean weekend = isWeekend(date);
                AvailabilityDtos.DayResponse day = availability.getOrDefault(date, Map.of()).get(staffKey);
                RosterScheduleDtos.Entry entry = assignments.get(new AssignmentKey(date, role, employee.name(), shift));
                String value;
                CellStyle cellStyle = weekend ? weekendBody : body;
                if (entry != null && entry.assigned()) {
                    value = compact(entry.start()) + "-" + compact(entry.end());
                } else if (isRest(day, shift)) {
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

    private Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> indexAvailability(
            List<AvailabilityDtos.DayResponse> availability) {
        Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> result = new HashMap<>();
        for (AvailabilityDtos.DayResponse day : availability) {
            result.computeIfAbsent(day.date(), ignored -> new HashMap<>())
                    .put(new StaffKey(day.employeeName(), day.jobRole()), day);
        }
        return result;
    }

    private Map<AssignmentKey, RosterScheduleDtos.Entry> indexAssignments(
            List<RosterScheduleDtos.Entry> entries) {
        Map<AssignmentKey, RosterScheduleDtos.Entry> result = new HashMap<>();
        for (RosterScheduleDtos.Entry entry : entries) {
            if (entry.assigned()) {
                String shift = entry.shift().equals("早班") ? "EARLY" : "EVENING";
                result.put(new AssignmentKey(entry.date(), entry.jobRole(), entry.employeeName(), shift), entry);
            }
        }
        return result;
    }

    private boolean isRest(AvailabilityDtos.DayResponse day, String shift) {
        if (day == null) return false;
        if (day.status() == AvailabilityStatus.UNAVAILABLE) return true;
        return shift.equals("EARLY") ? day.earlyUnavailable() : day.eveningUnavailable();
    }

    private String businessHours(LocalDate date, String shift) {
        if (shift.equals("EARLY")) return isWeekend(date) ? "11-16" : "11-15";
        return isWeekend(date) ? "16-00" : "17-00";
    }

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek().getValue() >= 6;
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

    private void set(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private record StaffKey(String name, String role) { }

    private record AssignmentKey(LocalDate date, String role, String name, String shift) { }
}
