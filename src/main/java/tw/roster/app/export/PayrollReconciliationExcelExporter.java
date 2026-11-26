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
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import tw.roster.app.service.AttendanceService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

@Component
public class PayrollReconciliationExcelExporter {

    public byte[] create(String branchName, AttendanceService.ReconciliationReport report) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = createHeaderStyle(wb);
            CellStyle textStyle = createCellStyle(wb, HorizontalAlignment.CENTER);
            CellStyle numStyle = createNumberStyle(wb);

            buildSummarySheet(wb, branchName, report, headerStyle, textStyle, numStyle);
            buildDetailSheet(wb, branchName, report, headerStyle, textStyle, numStyle);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("產生會計對帳報表失敗", e);
        }
    }

    private void buildSummarySheet(XSSFWorkbook wb, String branchName, AttendanceService.ReconciliationReport report,
                                   CellStyle headerStyle, CellStyle textStyle, CellStyle numStyle) {
        Sheet sheet = wb.createSheet("員工工時彙總對帳");
        String[] headers = {"分店", "員工姓名", "排班天數", "排班時數(h)", "實打天數", "實打總時數(h)",
                "差異時數(h)", "平日實打(h)", "假日實打(h)", "跨店支援(h)", "漏打下班卡"};
        Row headRow = sheet.createRow(0);
        headRow.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            Cell c = headRow.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(headerStyle);
        }
        int rowIdx = 1;
        for (AttendanceService.EmployeeSummary s : report.summaries()) {
            Row r = sheet.createRow(rowIdx++);
            r.setHeightInPoints(20);
            setText(r, 0, branchName == null ? "" : branchName, textStyle);
            setText(r, 1, s.employeeName(), textStyle);
            setInt(r, 2, s.scheduledDays(), textStyle);
            setHours(r, 3, s.scheduledMinutes(), numStyle);
            setInt(r, 4, s.actualDays(), textStyle);
            setHours(r, 5, s.actualMinutes(), numStyle);
            setHours(r, 6, s.diffMinutes(), numStyle);
            setHours(r, 7, s.weekdayActualMinutes(), numStyle);
            setHours(r, 8, s.holidayActualMinutes(), numStyle);
            setHours(r, 9, s.supportMinutes(), numStyle);
            setInt(r, 10, s.openClockCount(), textStyle);
        }
        int[] widths = {14, 16, 11, 13, 11, 14, 13, 13, 13, 13, 12};
        for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
    }

    private void buildDetailSheet(XSSFWorkbook wb, String branchName, AttendanceService.ReconciliationReport report,
                                  CellStyle headerStyle, CellStyle textStyle, CellStyle numStyle) {
        Sheet sheet = wb.createSheet("每日打卡與排班明細");
        String[] headers = {"分店", "日期", "日別", "員工姓名", "排班時段", "排班時數(h)",
                "支援分店", "上班打卡", "下班打卡", "實打時數(h)", "差異(分)", "備註", "主管修正"};
        Row headRow = sheet.createRow(0);
        headRow.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            Cell c = headRow.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(headerStyle);
        }
        int rowIdx = 1;
        for (AttendanceService.DailyDetail d : report.details()) {
            Row r = sheet.createRow(rowIdx++);
            r.setHeightInPoints(20);
            setText(r, 0, branchName == null ? "" : branchName, textStyle);
            setText(r, 1, d.date(), textStyle);
            setText(r, 2, d.dayType(), textStyle);
            setText(r, 3, d.employeeName(), textStyle);
            setText(r, 4, d.scheduledShift(), textStyle);
            setHours(r, 5, d.scheduledMinutes(), numStyle);
            setText(r, 6, d.supportBranch(), textStyle);
            setText(r, 7, d.clockIn(), textStyle);
            setText(r, 8, d.clockOut(), textStyle);
            setHours(r, 9, d.actualMinutes(), numStyle);
            setInt(r, 10, d.diffMinutes(), textStyle);
            setText(r, 11, d.note(), textStyle);
            setText(r, 12, d.adjustedBy(), textStyle);
        }
        int[] widths = {12, 13, 8, 14, 22, 13, 12, 14, 14, 13, 10, 22, 12};
        for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
    }

    private void setText(Row r, int col, String val, CellStyle style) {
        Cell c = r.createCell(col);
        c.setCellValue(val == null ? "" : val);
        c.setCellStyle(style);
    }

    private void setInt(Row r, int col, int val, CellStyle style) {
        Cell c = r.createCell(col);
        c.setCellValue(val);
        c.setCellStyle(style);
    }

    private void setHours(Row r, int col, int minutes, CellStyle style) {
        Cell c = r.createCell(col);
        c.setCellValue(Math.round((minutes / 60.0) * 100.0) / 100.0);
        c.setCellStyle(style);
    }

    private CellStyle createHeaderStyle(XSSFWorkbook wb) {
        CellStyle s = createCellStyle(wb, HorizontalAlignment.CENTER);
        s.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font f = wb.createFont();
        f.setBold(true);
        f.setColor(IndexedColors.WHITE.getIndex());
        s.setFont(f);
        return s;
    }

    private CellStyle createCellStyle(XSSFWorkbook wb, HorizontalAlignment align) {
        CellStyle s = wb.createCellStyle();
        s.setAlignment(align);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
        return s;
    }

    private CellStyle createNumberStyle(XSSFWorkbook wb) {
        CellStyle s = createCellStyle(wb, HorizontalAlignment.RIGHT);
        s.setDataFormat(wb.createDataFormat().getFormat("0.00"));
        return s;
    }
}
