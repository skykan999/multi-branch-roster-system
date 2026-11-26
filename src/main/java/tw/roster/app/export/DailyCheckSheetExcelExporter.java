package tw.roster.app.export;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import tw.roster.app.dto.RosterScheduleDtos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class DailyCheckSheetExcelExporter {
    private static final String WEEKDAYS = "一二三四五六日";
    private static final int MIN_ROWS_PER_ROLE = 6;
    private static final int[] COL_WIDTHS = {6, 11, 11, 10, 10, 6, 11, 11, 10, 10};

    public byte[] create(RosterScheduleDtos.ScheduleResponse schedule, LocalDate from, LocalDate to) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("每日管理檢查總表");
            configureA4Portrait(sheet);

            CellStyle titleLeft = titleStyle(workbook, HorizontalAlignment.LEFT);
            CellStyle titleCenter = titleStyle(workbook, HorizontalAlignment.CENTER);
            CellStyle header = borderedStyle(workbook, IndexedColors.GREY_25_PERCENT, true, 11);
            CellStyle body = borderedStyle(workbook, null, false, 13);

            List<LocalDate> dates = from.datesUntil(to.plusDays(1)).toList();
            int rowIdx = 0;

            for (int d = 0; d < dates.size(); d++) {
                LocalDate date = dates.get(d);
                rowIdx = writeDayBlock(sheet, rowIdx, date, schedule.entries(), titleLeft, titleCenter, header, body);

                boolean isSecondOnPage = (d % 2 == 1);
                boolean hasMore = (d < dates.size() - 1);
                if (hasMore) {
                    if (isSecondOnPage) {
                        sheet.setRowBreak(rowIdx - 1);
                    } else {
                        // Spacer between the 2 days on the same A4 portrait page
                        Row spacer = sheet.createRow(rowIdx++);
                        spacer.setHeightInPoints(22);
                    }
                }
            }

            for (int i = 0; i < COL_WIDTHS.length; i++) {
                sheet.setColumnWidth(i, COL_WIDTHS[i] * 256);
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("產生每日管理檢查總表 Excel 失敗", exception);
        }
    }

    private int writeDayBlock(Sheet sheet, int startRow, LocalDate date,
                              List<RosterScheduleDtos.Entry> entries,
                              CellStyle titleLeft, CellStyle titleCenter,
                              CellStyle header, CellStyle body) {
        int r = startRow;

        // Title row: 每日管理檢查總表 | 2026年 11月 25日 | 星期三  填表人：
        Row titleRow = sheet.createRow(r);
        titleRow.setHeightInPoints(28);
        sheet.addMergedRegion(new CellRangeAddress(r, r, 0, 2));
        sheet.addMergedRegion(new CellRangeAddress(r, r, 3, 5));
        sheet.addMergedRegion(new CellRangeAddress(r, r, 6, 9));
        set(titleRow, 0, "每日管理檢查總表", titleLeft);
        set(titleRow, 3, date.getYear() + "年 " + date.getMonthValue() + "月 " + date.getDayOfMonth() + "日", titleCenter);
        char weekday = WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1);
        set(titleRow, 6, "星期" + weekday + "    填表人：", titleLeft);
        r++;

        r = writeRoleSection(sheet, r, date, "內場", entries, header, body);
        r = writeRoleSection(sheet, r, date, "外場", entries, header, body);
        return r;
    }

    private int writeRoleSection(Sheet sheet, int startRow, LocalDate date, String role,
                                 List<RosterScheduleDtos.Entry> entries,
                                 CellStyle header, CellStyle body) {
        int r = startRow;
        Row headRow = sheet.createRow(r++);
        headRow.setHeightInPoints(24);
        String[] headers = {role, "早班區長", "工作時段", "主管簽名", "加班時數",
                role, "晚班區長", "工作時段", "主管簽名", "加班時數"};
        for (int c = 0; c < headers.length; c++) {
            set(headRow, c, headers[c], header);
        }

        List<StaffSlot> early = staffFor(entries, date, role, true);
        List<StaffSlot> evening = staffFor(entries, date, role, false);
        int rowCount = Math.max(MIN_ROWS_PER_ROLE, Math.max(early.size(), evening.size()));

        for (int i = 0; i < rowCount; i++) {
            Row row = sheet.createRow(r++);
            row.setHeightInPoints(25);
            StaffSlot left = i < early.size() ? early.get(i) : null;
            StaffSlot right = i < evening.size() ? evening.get(i) : null;

            set(row, 0, "", body);
            set(row, 1, left == null ? "" : left.name(), body);
            set(row, 2, left == null ? "" : left.timeRange(), body);
            set(row, 3, "", body);
            set(row, 4, "", body);

            set(row, 5, "", body);
            set(row, 6, right == null ? "" : right.name(), body);
            set(row, 7, right == null ? "" : right.timeRange(), body);
            set(row, 8, "", body);
            set(row, 9, "", body);
        }
        return r;
    }

    private List<StaffSlot> staffFor(List<RosterScheduleDtos.Entry> entries, LocalDate date,
                                     String role, boolean early) {
        Map<String, List<RosterScheduleDtos.Entry>> byEmp = new LinkedHashMap<>();
        entries.stream()
                .filter(e -> e.assigned()
                        && date.equals(e.date())
                        && role.equals(e.jobRole())
                        && (early ? "早班".equals(e.shift()) : !"早班".equals(e.shift()))
                        && e.employeeName() != null && !e.employeeName().isBlank())
                .sorted(Comparator.comparing(RosterScheduleDtos.Entry::start)
                        .thenComparing(RosterScheduleDtos.Entry::employeeName, String.CASE_INSENSITIVE_ORDER))
                .forEach(e -> byEmp.computeIfAbsent(e.employeeName(), ignored -> new ArrayList<>()).add(e));

        List<StaffSlot> result = new ArrayList<>();
        byEmp.forEach((name, list) -> {
            String timeRange = list.stream()
                    .map(e -> (e.supportBranch() != null && !e.supportBranch().isBlank())
                            ? e.supportBranch().trim()
                            : compact(e.start()) + "-" + compact(e.end()))
                    .collect(Collectors.joining("；"));
            result.add(new StaffSlot(name, timeRange));
        });
        return result;
    }

    private void configureA4Portrait(Sheet sheet) {
        PrintSetup ps = sheet.getPrintSetup();
        ps.setPaperSize(PrintSetup.A4_PAPERSIZE);
        ps.setLandscape(false);
        ps.setFitWidth((short) 1);
        ps.setFitHeight((short) 0);
        sheet.setFitToPage(true);
        sheet.setAutobreaks(false);
        sheet.setHorizontallyCenter(true);
        sheet.setVerticallyCenter(true);
        sheet.setMargin(PageMargin.TOP, 0.25);
        sheet.setMargin(PageMargin.BOTTOM, 0.25);
        sheet.setMargin(PageMargin.LEFT, 0.2);
        sheet.setMargin(PageMargin.RIGHT, 0.2);
        sheet.setMargin(PageMargin.HEADER, 0.1);
        sheet.setMargin(PageMargin.FOOTER, 0.1);
    }

    private String compact(String time) {
        LocalTime value = LocalTime.parse(time);
        if (value.equals(LocalTime.MIDNIGHT)) return "00";
        if (value.getMinute() == 0) return Integer.toString(value.getHour());
        if (value.getMinute() == 30) return value.getHour() + ".5";
        return value.format(DateTimeFormatter.ofPattern("H:mm"));
    }

    private CellStyle titleStyle(XSSFWorkbook workbook, HorizontalAlignment align) {
        CellStyle style = workbook.createCellStyle();
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        font.setFontName("Microsoft JhengHei");
        style.setFont(font);
        return style;
    }

    private CellStyle borderedStyle(XSSFWorkbook workbook, IndexedColors fill, boolean bold, int fontSize) {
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
        font.setFontHeightInPoints((short) fontSize);
        font.setFontName("Microsoft JhengHei");
        style.setFont(font);
        return style;
    }

    private void set(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private record StaffSlot(String name, String timeRange) { }
}
