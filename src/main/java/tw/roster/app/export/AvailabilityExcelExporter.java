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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class AvailabilityExcelExporter {
    private static final DateTimeFormatter DATE_LABEL = DateTimeFormatter.ofPattern("M月d日");
    private static final String WEEKDAYS = "一二三四五六日";

    public byte[] create(List<AvailabilityDtos.DayResponse> days, LocalDate from, LocalDate to) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            List<LocalDate> dates = from.datesUntil(to.plusDays(1)).toList();
            Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> byDate = indexDays(days);
            List<StaffKey> staff = staffList(days);

            createMatrixSheet(workbook, dates, staff, byDate);
            createDetailSheet(workbook, days);

            workbook.write(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("產生 Excel 檔案失敗", exception);
        }
    }

    private void createMatrixSheet(XSSFWorkbook workbook, List<LocalDate> dates, List<StaffKey> staff,
                                   Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> byDate) {
        Sheet sheet = workbook.createSheet("班表檢視");
        CellStyle header = style(workbook, IndexedColors.DARK_GREEN, true, IndexedColors.WHITE);
        CellStyle weekdayHeader = style(workbook, IndexedColors.GREY_25_PERCENT, true, IndexedColors.BLACK);
        CellStyle weekendHeader = style(workbook, IndexedColors.LIGHT_YELLOW, true, IndexedColors.BLACK);
        CellStyle labelStyle = style(workbook, IndexedColors.GREY_25_PERCENT, true, IndexedColors.BLACK);
        CellStyle shiftStyle = style(workbook, IndexedColors.DARK_GREEN, true, IndexedColors.WHITE);
        CellStyle body = style(workbook, null, false, IndexedColors.BLACK);
        CellStyle weekendBody = style(workbook, IndexedColors.LIGHT_YELLOW, false, IndexedColors.BLACK);

        int row = writeShiftSection(sheet, 0, "早班", "EARLY", dates, staff, byDate,
                header, weekdayHeader, weekendHeader, labelStyle, shiftStyle, body, weekendBody);
        writeShiftSection(sheet, row + 1, "晚班", "EVENING", dates, staff, byDate,
                header, weekdayHeader, weekendHeader, labelStyle, shiftStyle, body, weekendBody);

        sheet.setColumnWidth(0, 9 * 256);
        sheet.setColumnWidth(1, 17 * 256);
        sheet.setColumnWidth(2, 11 * 256);
        for (int i = 0; i < dates.size(); i++) {
            sheet.setColumnWidth(i + 3, 12 * 256);
        }
        // iOS/Safari spreadsheet previews can render the frozen panes with
        // the last fixed column at the far left, making the role header look
        // like it precedes the dates and shifting the weekday row visually.
        // Keep the matrix un-frozen so all three identity columns stay in
        // their natural order before the date columns on every viewer.
        sheet.getPrintSetup().setLandscape(true);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);
        sheet.setFitToPage(true);
        sheet.setAutobreaks(true);
    }

    private int writeShiftSection(Sheet sheet, int startRow, String shiftLabel, String shift,
                                  List<LocalDate> dates, List<StaffKey> staff,
                                  Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> byDate,
                                  CellStyle dateHeader, CellStyle weekdayHeader, CellStyle weekendHeader,
                                  CellStyle labelStyle, CellStyle shiftStyle, CellStyle body, CellStyle weekendBody) {
        int firstStaffRow = startRow + 3;
        int staffRows = Math.max(staff.size(), 1);
        int lastRow = firstStaffRow + staffRows - 1;
        sheet.addMergedRegion(new CellRangeAddress(startRow, lastRow, 0, 0));
        sheet.addMergedRegion(new CellRangeAddress(startRow, startRow + 1, 1, 1));
        sheet.addMergedRegion(new CellRangeAddress(startRow, startRow + 1, 2, 2));

        Row dateRow = sheet.createRow(startRow);
        Row weekdayRow = sheet.createRow(startRow + 1);
        Row hoursRow = sheet.createRow(startRow + 2);
        setCell(dateRow, 0, shiftLabel, shiftStyle);
        setCell(dateRow, 1, "員工", dateHeader);
        setCell(dateRow, 2, "職務", dateHeader);
        setCell(weekdayRow, 1, "", dateHeader);
        setCell(weekdayRow, 2, "", dateHeader);
        setCell(hoursRow, 1, "營業時段", labelStyle);
        setCell(hoursRow, 2, "", labelStyle);

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            int column = i + 3;
            boolean weekend = isWeekend(date);
            setCell(dateRow, column, date.format(DATE_LABEL), weekend ? weekendHeader : dateHeader);
            setCell(weekdayRow, column, "" + WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1),
                    weekend ? weekendHeader : weekdayHeader);
            setCell(hoursRow, column, businessHours(date, shift), weekend ? weekendBody : body);
        }

        for (int i = 0; i < staffRows; i++) {
            Row staffRow = sheet.createRow(firstStaffRow + i);
            if (i < staff.size()) {
                StaffKey person = staff.get(i);
                setCell(staffRow, 1, person.employeeName(), body);
                setCell(staffRow, 2, person.jobRole(), body);
                for (int j = 0; j < dates.size(); j++) {
                    LocalDate date = dates.get(j);
                    AvailabilityDtos.DayResponse record = byDate.getOrDefault(date, Map.of()).get(person);
                    String value = record == null ? ""
                            : record.status() == AvailabilityStatus.UNAVAILABLE
                            ? "休" : availabilityInShift(record, date, shift);
                    if (record != null && record.status() == AvailabilityStatus.AVAILABLE
                            && ((shift.equals("EARLY") && record.earlyUnavailable())
                            || (shift.equals("EVENING") && record.eveningUnavailable()))) {
                        value = "休";
                    }
                    setCell(staffRow, j + 3, value, isWeekend(date) ? weekendBody : body);
                }
            } else {
                setCell(staffRow, 1, "", body);
                setCell(staffRow, 2, "", body);
                for (int j = 0; j < dates.size(); j++) {
                    setCell(staffRow, j + 3, "", isWeekend(dates.get(j)) ? weekendBody : body);
                }
            }
        }
        return lastRow + 1;
    }

    private void createDetailSheet(XSSFWorkbook workbook, List<AvailabilityDtos.DayResponse> days) {
        Sheet sheet = workbook.createSheet("填報明細");
        CellStyle headerStyle = style(workbook, IndexedColors.DARK_GREEN, true, IndexedColors.WHITE);
        Row header = sheet.createRow(0);
        String[] headers = {"日期", "星期", "員工姓名", "職務", "狀態", "可上班時段"};
        for (int i = 0; i < headers.length; i++) {
            setCell(header, i, headers[i], headerStyle);
        }
        int rowIndex = 1;
        for (AvailabilityDtos.DayResponse day : days) {
            Row row = sheet.createRow(rowIndex++);
            setCell(row, 0, day.date().format(DateTimeFormatter.ISO_LOCAL_DATE), null);
            setCell(row, 1, "週" + WEEKDAYS.charAt(day.date().getDayOfWeek().getValue() - 1), null);
            setCell(row, 2, day.employeeName(), null);
            setCell(row, 3, day.jobRole(), null);
            List<String> unavailableShifts = new ArrayList<>();
            if (day.earlyUnavailable()) unavailableShifts.add("早班休");
            if (day.eveningUnavailable()) unavailableShifts.add("晚班休");
            String status = day.status() == AvailabilityStatus.UNAVAILABLE ? "無法上班"
                    : unavailableShifts.isEmpty() ? "可上班" : "可上班（" + String.join("；", unavailableShifts) + "）";
            setCell(row, 4, status, null);
            String slots = day.status() == AvailabilityStatus.UNAVAILABLE ? "—" : day.slots().stream()
                    .map(slot -> slot.start() + "–" + slot.end())
                    .reduce((left, right) -> left + "；" + right)
                    .orElse("");
            if (day.status() == AvailabilityStatus.AVAILABLE && !unavailableShifts.isEmpty()) {
                String offText = String.join("；", unavailableShifts);
                slots = slots.isEmpty() ? offText : slots + "；" + offText;
            }
            setCell(row, 5, slots, null);
        }
        sheet.setAutoFilter(new CellRangeAddress(0, Math.max(0, rowIndex - 1), 0, headers.length - 1));
        sheet.createFreezePane(0, 1);
        int[] widths = {15, 10, 20, 14, 14, 36};
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }

    private Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> indexDays(
            List<AvailabilityDtos.DayResponse> days) {
        Map<LocalDate, Map<StaffKey, AvailabilityDtos.DayResponse>> result = new HashMap<>();
        for (AvailabilityDtos.DayResponse day : days) {
            result.computeIfAbsent(day.date(), ignored -> new HashMap<>())
                    .put(new StaffKey(day.employeeName(), day.jobRole()), day);
        }
        return result;
    }

    private List<StaffKey> staffList(List<AvailabilityDtos.DayResponse> days) {
        Set<StaffKey> unique = new LinkedHashSet<>();
        days.forEach(day -> unique.add(new StaffKey(day.employeeName(), day.jobRole())));
        Collator chinese = Collator.getInstance(Locale.forLanguageTag("zh-TW"));
        return unique.stream().sorted(Comparator
                .comparingInt((StaffKey staff) -> roleOrder(staff.jobRole()))
                .thenComparing(StaffKey::employeeName, chinese)).toList();
    }

    private int roleOrder(String role) {
        return switch (role) {
            case "外場" -> 0;
            case "內場" -> 1;
            case "打烊" -> 2;
            default -> 3;
        };
    }

    private String businessHours(LocalDate date, String shift) {
        return switch (shift) {
            case "EARLY" -> isWeekend(date) ? "11-17" : "11-15";
            case "EVENING" -> "17-00";
            default -> "";
        };
    }

    private String availabilityInShift(AvailabilityDtos.DayResponse day, LocalDate date, String shift) {
        int shiftStart = switch (shift) {
            case "EARLY" -> 11 * 60;
            case "EVENING" -> 17 * 60;
            default -> 0;
        };
        int shiftEnd = switch (shift) {
            case "EARLY" -> isWeekend(date) ? 17 * 60 : 15 * 60;
            case "EVENING" -> 24 * 60;
            default -> 0;
        };
        List<String> matches = new ArrayList<>();
        for (AvailabilityDtos.SlotResponse slot : day.slots()) {
            int slotStart = toMinutes(LocalTime.parse(slot.start()));
            int slotEnd = toMinutes(LocalTime.parse(slot.end()));
            if (slotEnd == 0) {
                slotEnd = 24 * 60;
            } else if (slotEnd < slotStart) {
                slotEnd += 24 * 60;
            }
            int from = Math.max(slotStart, shiftStart);
            int to = Math.min(slotEnd, shiftEnd);
            if (to > from) {
                matches.add(compactTime(from) + "-" + compactTime(to));
            }
        }
        return String.join("；", matches);
    }

    private int toMinutes(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    private String compactTime(int minuteOfDay) {
        if (minuteOfDay >= 24 * 60) {
            return "00";
        }
        int hours = minuteOfDay / 60;
        int minutes = minuteOfDay % 60;
        if (minutes == 0) {
            return Integer.toString(hours);
        }
        if (minutes == 30) {
            return hours + ".5";
        }
        return String.format("%02d:%02d", hours, minutes);
    }

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private void setCell(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value == null ? "" : value);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private CellStyle style(XSSFWorkbook workbook, IndexedColors fill, boolean bold, IndexedColors fontColor) {
        CellStyle style = workbook.createCellStyle();
        if (fill != null) {
            style.setFillForegroundColor(fill.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        Font font = workbook.createFont();
        font.setBold(bold);
        font.setColor(fontColor.getIndex());
        style.setFont(font);
        return style;
    }

    private record StaffKey(String employeeName, String jobRole) {
    }
}
