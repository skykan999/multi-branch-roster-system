package tw.roster.app.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.domain.AppUser;
import tw.roster.app.export.PayrollReconciliationExcelExporter;
import tw.roster.app.service.AttendanceService;
import tw.roster.app.service.BranchService;
import tw.roster.app.service.HqOverviewService;
import tw.roster.app.service.LineNotifyService;
import tw.roster.app.service.PublishedScheduleService;
import tw.roster.app.service.RosterScheduleService;
import tw.roster.app.service.TaiwanHolidayImportService;
import tw.roster.app.service.UserAccountService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/manager")
public class OperationsController {
    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final UserAccountService userAccountService;
    private final BranchService branchService;
    private final TaiwanHolidayImportService holidayImportService;
    private final LineNotifyService lineNotifyService;
    private final HqOverviewService hqOverviewService;
    private final PublishedScheduleService publishedScheduleService;
    private final AttendanceService attendanceService;
    private final PayrollReconciliationExcelExporter reconciliationExporter;

    public OperationsController(UserAccountService userAccountService,
                                BranchService branchService,
                                TaiwanHolidayImportService holidayImportService,
                                LineNotifyService lineNotifyService,
                                HqOverviewService hqOverviewService,
                                PublishedScheduleService publishedScheduleService,
                                AttendanceService attendanceService,
                                PayrollReconciliationExcelExporter reconciliationExporter) {
        this.userAccountService = userAccountService;
        this.branchService = branchService;
        this.holidayImportService = holidayImportService;
        this.lineNotifyService = lineNotifyService;
        this.hqOverviewService = hqOverviewService;
        this.publishedScheduleService = publishedScheduleService;
        this.attendanceService = attendanceService;
        this.reconciliationExporter = reconciliationExporter;
    }

    @PostMapping("/special-dates/import-tw")
    public TaiwanHolidayImportService.ImportResult importTaiwanHolidays(
            @RequestParam int year, Authentication authentication) {
        requireAdmin(authentication);
        return holidayImportService.importYear(year);
    }

    @GetMapping("/line/config")
    public LineNotifyService.LineConfigStatus lineConfig(Authentication authentication) {
        requireAdmin(authentication);
        return lineNotifyService.getConfigStatus();
    }

    @PutMapping("/line/token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveLineToken(@RequestBody TokenRequest request, Authentication authentication) {
        requireAdmin(authentication);
        lineNotifyService.saveChannelAccessToken(request == null ? "" : request.token());
    }

    @PutMapping("/branches/{id}/line-target")
    public BranchService.BranchItem updateBranchLineTarget(@PathVariable Long id,
                                                           @RequestBody LineTargetRequest request,
                                                           Authentication authentication) {
        requireAdmin(authentication);
        return branchService.updateLineTargetId(id, request == null ? null : request.lineTargetId());
    }

    @PostMapping("/line/test")
    public Map<String, String> testLinePush(@RequestParam(required = false) Long branchId,
                                            Authentication authentication) {
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        String branchName = branchService.findNameById(effectiveBranch);
        lineNotifyService.pushToBranch(effectiveBranch,
                "【系統測試通知】\n分店「" + (branchName == null ? effectiveBranch : branchName)
                        + "」已成功連線排班系統 LINE 推播！");
        return Map.of("message", "已發送測試訊息至 LINE 群組");
    }

    @PostMapping("/line/push-missing")
    public Map<String, String> pushMissingReporters(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        List<String> missing = hqOverviewService.findMissingReporters(effectiveBranch, from, to);
        if (missing.isEmpty()) {
            throw new IllegalArgumentException("此區間所有員工均已完成填報，無需催填");
        }
        String branchName = branchService.findNameById(effectiveBranch);
        String msg = "【" + (branchName == null ? "" : branchName + " ") + "排班催填提醒】\n"
                + "以下同事尚未填寫 " + from + "～" + to + " 可排班時間，請儘速登入回報：\n"
                + String.join("\n", missing.stream().map(n -> "・" + n).toList());
        lineNotifyService.pushToBranch(effectiveBranch, msg);
        return Map.of("message", "已推播催填名單（共 " + missing.size() + " 人）至 LINE 群組");
    }

    @PostMapping("/line/push-schedule")
    public Map<String, String> pushSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        var saved = publishedScheduleService.findForPeriod(effectiveBranch, from, to)
                .orElseThrow(() -> new IllegalArgumentException("此區間尚未儲存或發布班表，請先儲存後再推播"));
        String branchName = branchService.findNameById(effectiveBranch);
        String msg = "【" + (branchName == null ? "" : branchName + " ") + "正式班表通知】\n"
                + "區間：" + from + " ～ " + to + "\n"
                + "狀態：" + ("PUBLISHED".equals(saved.status()) ? "已正式發布" : "草案") + "\n"
                + "已安排必要班位：" + saved.assignedRequiredSlots() + "/" + saved.requiredSlots() + "\n"
                + "請各位同仁登入排班系統「我的正式班表」查看個人排班明細。";
        lineNotifyService.pushToBranch(effectiveBranch, msg);
        return Map.of("message", "已推播班表通知至 LINE 群組");
    }

    @GetMapping("/attendance/reconciliation")
    public AttendanceService.ReconciliationReport reconciliation(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        return attendanceService.buildReconciliation(resolveBranchId(authentication, branchId), from, to);
    }

    @PostMapping("/attendance/manual")
    @ResponseStatus(HttpStatus.CREATED)
    public AttendanceService.AttendanceItem createManualAttendance(
            @RequestBody ManualAttendanceRequest request,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        LocalDateTime inTime = LocalDateTime.parse(request.clockIn());
        LocalDateTime outTime = request.clockOut() == null || request.clockOut().isBlank()
                ? null : LocalDateTime.parse(request.clockOut());
        return attendanceService.createManualRecord(effectiveBranch, request.employeeName(),
                inTime, outTime, request.note(), authentication.getName());
    }

    @PutMapping("/attendance/{id}")
    public AttendanceService.AttendanceItem adjustAttendance(
            @PathVariable Long id,
            @RequestBody AdjustAttendanceRequest request,
            Authentication authentication) {
        AppUser actor = requireActor(authentication);
        LocalDateTime inTime = LocalDateTime.parse(request.clockIn());
        LocalDateTime outTime = request.clockOut() == null || request.clockOut().isBlank()
                ? null : LocalDateTime.parse(request.clockOut());
        return attendanceService.adjustRecord(id, inTime, outTime, request.note(),
                actor.getUsername(), actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @GetMapping("/attendance/reconciliation.xlsx")
    public ResponseEntity<byte[]> exportReconciliationExcel(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        String branchName = branchService.findNameById(effectiveBranch);
        AttendanceService.ReconciliationReport report = attendanceService.buildReconciliation(effectiveBranch, from, to);
        byte[] bytes = reconciliationExporter.create(branchName, report);
        String prefix = branchName == null || branchName.isBlank() ? "" : branchName + "-";
        String filename = prefix + "會計工時對帳表-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(bytes);
    }

    private AppUser requireActor(Authentication authentication) {
        return userAccountService.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("找不到對應的管理帳號"));
    }

    private void requireAdmin(Authentication authentication) {
        AppUser actor = requireActor(authentication);
        if (!"ADMIN".equals(actor.getRole())) {
            throw new IllegalArgumentException("此操作僅限總部管理員使用");
        }
    }

    private Long resolveBranchId(Authentication authentication, Long requestedBranchId) {
        AppUser actor = requireActor(authentication);
        if ("ADMIN".equals(actor.getRole())) {
            return requestedBranchId != null ? requestedBranchId : branchService.defaultBranchId();
        }
        return actor.getBranchId() != null ? actor.getBranchId() : branchService.defaultBranchId();
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > RosterScheduleService.MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("查詢區間不可超過 " + RosterScheduleService.MAX_RANGE_DAYS + " 天");
        }
    }

    public record TokenRequest(String token) { }

    public record LineTargetRequest(String lineTargetId) { }

    public record ManualAttendanceRequest(String employeeName, String clockIn, String clockOut, String note) { }

    public record AdjustAttendanceRequest(String clockIn, String clockOut, String note) { }
}
