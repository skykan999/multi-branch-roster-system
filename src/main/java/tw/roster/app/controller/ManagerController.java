package tw.roster.app.controller;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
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
import tw.roster.app.domain.EmployeePriority;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.dto.RosterScheduleDtos;
import tw.roster.app.dto.ShiftRequirementDtos;
import tw.roster.app.export.AvailabilityExcelExporter;
import tw.roster.app.export.DailyCheckSheetExcelExporter;
import tw.roster.app.export.RosterScheduleExcelExporter;
import tw.roster.app.service.AvailabilityService;
import tw.roster.app.service.BranchService;
import tw.roster.app.service.EmployeePriorityService;
import tw.roster.app.service.HqOverviewService;
import tw.roster.app.service.LineNotifyService;
import tw.roster.app.service.PublishedScheduleService;
import tw.roster.app.service.RosterScheduleService;
import tw.roster.app.service.ShiftChangeRequestService;
import tw.roster.app.service.ShiftRequirementService;
import tw.roster.app.service.SpecialDateService;
import tw.roster.app.service.SubmissionLockService;
import tw.roster.app.service.UserAccountService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private final DailyCheckSheetExcelExporter dailyCheckSheetExcelExporter;
    private final ShiftRequirementService shiftRequirementService;
    private final UserAccountService userAccountService;
    private final SubmissionLockService submissionLockService;
    private final PublishedScheduleService publishedScheduleService;
    private final BranchService branchService;
    private final HqOverviewService hqOverviewService;
    private final ShiftChangeRequestService shiftChangeRequestService;
    private final SpecialDateService specialDateService;
    private final LineNotifyService lineNotifyService;

    public ManagerController(AvailabilityService service, AvailabilityExcelExporter excelExporter,
                             EmployeePriorityService priorityService, RosterScheduleService scheduleService,
                             RosterScheduleExcelExporter scheduleExcelExporter,
                             DailyCheckSheetExcelExporter dailyCheckSheetExcelExporter,
                             ShiftRequirementService shiftRequirementService,
                             UserAccountService userAccountService,
                             SubmissionLockService submissionLockService,
                             PublishedScheduleService publishedScheduleService,
                             BranchService branchService,
                             HqOverviewService hqOverviewService,
                             ShiftChangeRequestService shiftChangeRequestService,
                             SpecialDateService specialDateService,
                             LineNotifyService lineNotifyService) {
        this.service = service;
        this.excelExporter = excelExporter;
        this.priorityService = priorityService;
        this.scheduleService = scheduleService;
        this.scheduleExcelExporter = scheduleExcelExporter;
        this.dailyCheckSheetExcelExporter = dailyCheckSheetExcelExporter;
        this.shiftRequirementService = shiftRequirementService;
        this.userAccountService = userAccountService;
        this.submissionLockService = submissionLockService;
        this.publishedScheduleService = publishedScheduleService;
        this.branchService = branchService;
        this.hqOverviewService = hqOverviewService;
        this.shiftChangeRequestService = shiftChangeRequestService;
        this.specialDateService = specialDateService;
        this.lineNotifyService = lineNotifyService;
    }

    @GetMapping("/availability")
    public List<AvailabilityDtos.DayResponse> availability(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        return service.findBetween(resolveBranchId(authentication, branchId), from, to);
    }

    @GetMapping("/employees")
    public List<EmployeeListItem> employees(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        Map<String, EmployeePriority> priorityMap = priorityService.findAllByName();
        Map<String, Set<String>> rolesByName = new LinkedHashMap<>();
        service.findBetween(effectiveBranch, from, to).forEach(day -> {
            Set<String> roles = rolesByName.computeIfAbsent(day.employeeName(), ignored -> new LinkedHashSet<>());
            if (day.jobRole().equals("內場") || day.jobRole().equals("內外場")) roles.add("內場");
            if (day.jobRole().equals("外場") || day.jobRole().equals("內外場")) roles.add("外場");
        });
        return rolesByName.keySet().stream().sorted(String.CASE_INSENSITIVE_ORDER)
                .map(name -> {
                    EmployeePriority priority = priorityMap.get(name);
                    return new EmployeeListItem(name, priority != null,
                            priority == null ? null : priority.getPriorityRole(),
                            priority == null ? null : priority.getPriorityRank(),
                            List.copyOf(rolesByName.get(name)));
                }).toList();
    }

    @PutMapping("/priority")
    public ResponseEntity<Void> setPriority(@RequestBody PriorityUpdate request) {
        priorityService.setPriority(request.employeeName(), request.prioritized(), request.priorityRole(),
                request.priorityRank());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/shift-rules")
    public List<ShiftRequirementDtos.RuleItem> shiftRules(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return shiftRequirementService.findAll(resolveBranchId(authentication, branchId));
    }

    @PutMapping("/shift-rules")
    public List<ShiftRequirementDtos.RuleItem> saveShiftRules(
            @RequestParam(required = false) Long branchId,
            @Valid @RequestBody ShiftRequirementDtos.SaveRequest request,
            Authentication authentication) {
        return shiftRequirementService.replaceAll(resolveBranchId(authentication, branchId), request.rules());
    }

    @PostMapping("/shift-rules/reset")
    public List<ShiftRequirementDtos.RuleItem> resetShiftRules(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return shiftRequirementService.resetDefaults(resolveBranchId(authentication, branchId));
    }

    @GetMapping("/users")
    public List<UserAccountService.UserSummary> users(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        AppUser actor = requireActor(authentication);
        boolean isAdmin = "ADMIN".equals(actor.getRole());
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        return userAccountService.listUsersByBranch(effectiveBranch, isAdmin);
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserAccountService.UserSummary createUser(@RequestBody CreateUserRequest request,
                                                     @RequestParam(required = false) Long branchId,
                                                     Authentication authentication) {
        requireAdmin(authentication);
        Long effectiveBranch = resolveBranchId(authentication, branchId != null ? branchId : request.branchId());
        return userAccountService.createUserDirect(
                request.username(), request.displayName(), request.rosterName(),
                request.password(), request.role(), effectiveBranch);
    }

    @DeleteMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUser(@PathVariable Long id, Authentication authentication) {
        AppUser actor = requireActor(authentication);
        userAccountService.deleteUser(id, actor.getUsername(), actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @PutMapping("/users/{id}/name")
    public UserAccountService.UserSummary renameUser(@PathVariable Long id,
                                                     @RequestBody RenameUserRequest request,
                                                     Authentication authentication) {
        AppUser actor = requireActor(authentication);
        return userAccountService.renameUser(id, request.displayName(), actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @PutMapping("/users/{id}/roster-name")
    public UserAccountService.UserSummary updateRosterName(@PathVariable Long id,
                                                           @RequestBody RosterNameRequest request,
                                                           Authentication authentication) {
        requireAdmin(authentication);
        return userAccountService.updateRosterName(id, request.rosterName());
    }

    @PutMapping("/users/{id}/role")
    public UserAccountService.UserSummary updateUserRole(@PathVariable Long id,
                                                         @RequestBody RoleUpdateRequest request,
                                                         Authentication authentication) {
        requireAdmin(authentication);
        AppUser actor = requireActor(authentication);
        return userAccountService.updateUserRole(id, request.role(), request.branchId(), actor.getUsername());
    }

    @PostMapping("/users/{id}/reset-password")
    public UserAccountService.PasswordResetResult resetUserPassword(@PathVariable Long id,
                                                                    Authentication authentication) {
        AppUser actor = requireActor(authentication);
        return userAccountService.resetUserPassword(id, actor.getUsername(), actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @PutMapping("/users/{id}/branch")
    public UserAccountService.UserSummary transferUserBranch(@PathVariable Long id,
                                                             @RequestBody TransferBranchRequest request,
                                                             Authentication authentication) {
        requireAdmin(authentication);
        return userAccountService.transferUserBranch(id, request.branchId());
    }

    @PutMapping("/users/{id}/active")
    public UserAccountService.UserSummary setUserActive(@PathVariable Long id,
                                                        @RequestBody ActiveUpdateRequest request,
                                                        Authentication authentication) {
        AppUser actor = requireActor(authentication);
        return userAccountService.setUserActive(id, request.active(), actor.getUsername(),
                actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @GetMapping("/missing-reporters")
    public List<String> missingReporters(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        return hqOverviewService.findMissingReporters(resolveBranchId(authentication, branchId), from, to);
    }

    @GetMapping("/hq-overview")
    public List<HqOverviewService.BranchOverview> hqOverview(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        requireAdmin(authentication);
        validateRange(from, to);
        return hqOverviewService.getOverview(from, to);
    }

    @GetMapping("/incoming-support")
    public List<PublishedScheduleService.IncomingSupportItem> incomingSupport(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        String branchName = branchService.findNameById(effectiveBranch);
        return publishedScheduleService.findIncomingSupport(effectiveBranch, branchName, from, to);
    }

    @GetMapping("/schedule-logs")
    public List<PublishedScheduleService.AuditLogItem> scheduleLogs(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return publishedScheduleService.listAuditLogs(resolveBranchId(authentication, branchId));
    }

    @GetMapping("/shift-requests")
    public List<ShiftChangeRequestService.RequestItem> shiftRequests(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return shiftChangeRequestService.listByBranch(resolveBranchId(authentication, branchId));
    }

    @PostMapping("/shift-requests/{id}/approve")
    public ShiftChangeRequestService.RequestItem approveShiftRequest(
            @PathVariable Long id,
            @RequestBody(required = false) ReviewRequest request,
            Authentication authentication) {
        AppUser actor = requireActor(authentication);
        String note = request == null ? null : request.note();
        return shiftChangeRequestService.review(id, true, note, actor.getUsername(),
                actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @PostMapping("/shift-requests/{id}/reject")
    public ShiftChangeRequestService.RequestItem rejectShiftRequest(
            @PathVariable Long id,
            @RequestBody(required = false) ReviewRequest request,
            Authentication authentication) {
        AppUser actor = requireActor(authentication);
        String note = request == null ? null : request.note();
        return shiftChangeRequestService.review(id, false, note, actor.getUsername(),
                actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @GetMapping("/branches")
    public List<BranchService.BranchItem> branches() {
        return branchService.listAll();
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    public BranchService.BranchItem createBranch(@RequestBody BranchRequest request, Authentication authentication) {
        requireAdmin(authentication);
        return branchService.create(request.name());
    }

    @PutMapping("/branches/{id}")
    public BranchService.BranchItem renameBranch(@PathVariable Long id, @RequestBody BranchRequest request,
                                                 Authentication authentication) {
        requireAdmin(authentication);
        return branchService.rename(id, request.name());
    }

    @DeleteMapping("/branches/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBranch(@PathVariable Long id, Authentication authentication) {
        requireAdmin(authentication);
        branchService.delete(id);
    }

    @GetMapping("/invites")
    public List<UserAccountService.InviteSummary> invites(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return userAccountService.listInvitesByBranch(resolveBranchId(authentication, branchId));
    }

    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public UserAccountService.InviteSummary createInvite(@RequestBody InviteCreateRequest request,
                                                         @RequestParam(required = false) Long branchId,
                                                         Authentication authentication) {
        AppUser actor = requireActor(authentication);
        boolean isAdmin = "ADMIN".equals(actor.getRole());
        Long effectiveBranch = resolveBranchId(authentication, branchId != null ? branchId : request.branchId());
        String targetRole = isAdmin && "MANAGER".equalsIgnoreCase(request.targetRole()) ? "MANAGER" : "EMPLOYEE";
        int days = request.validDays() == null ? 7 : request.validDays();
        int maxUses = request.maxUses() == null ? 1 : request.maxUses();
        return userAccountService.createInvite(
                request.employeeName(), effectiveBranch, targetRole, days, actor.getUsername(), maxUses);
    }

    @PostMapping("/invites/{id}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvite(@PathVariable Long id, Authentication authentication) {
        AppUser actor = requireActor(authentication);
        userAccountService.revokeInvite(id, actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @DeleteMapping("/invites/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteInvite(@PathVariable Long id, Authentication authentication) {
        AppUser actor = requireActor(authentication);
        userAccountService.deleteInvite(id, actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @GetMapping("/locks")
    public List<SubmissionLockService.LockItem> locks(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return submissionLockService.listAll(resolveBranchId(authentication, branchId));
    }

    @PostMapping("/locks")
    @ResponseStatus(HttpStatus.CREATED)
    public SubmissionLockService.LockItem createLock(@RequestBody LockCreateRequest request,
                                                     @RequestParam(required = false) Long branchId,
                                                     Authentication authentication) {
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        LocalDate from = LocalDate.parse(request.periodFrom());
        LocalDate to = LocalDate.parse(request.periodTo());
        LocalDateTime deadline = LocalDateTime.parse(request.deadlineAt());
        return submissionLockService.create(effectiveBranch, from, to, deadline, request.note(), authentication.getName());
    }

    @DeleteMapping("/locks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteLock(@PathVariable Long id, Authentication authentication) {
        AppUser actor = requireActor(authentication);
        submissionLockService.delete(id, actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @GetMapping("/special-dates")
    public List<SpecialDateService.SpecialDateItem> specialDates(
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return specialDateService.listForBranch(resolveBranchId(authentication, branchId));
    }

    @PostMapping("/special-dates")
    @ResponseStatus(HttpStatus.CREATED)
    public SpecialDateService.SpecialDateItem upsertSpecialDate(
            @RequestBody SpecialDateRequest request,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        AppUser actor = requireActor(authentication);
        boolean isAdmin = "ADMIN".equals(actor.getRole());
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        LocalDate date = LocalDate.parse(request.specialDate());
        return specialDateService.upsert(effectiveBranch, Boolean.TRUE.equals(request.global()),
                date, request.dayMode(), request.label(), isAdmin);
    }

    @DeleteMapping("/special-dates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSpecialDate(@PathVariable Long id, Authentication authentication) {
        AppUser actor = requireActor(authentication);
        specialDateService.delete(id, actor.getBranchId(), "ADMIN".equals(actor.getRole()));
    }

    @GetMapping("/published-schedule")
    public ResponseEntity<PublishedScheduleService.PublishedScheduleView> getPublishedSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        return publishedScheduleService.findForPeriod(resolveBranchId(authentication, branchId), from, to)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/published-schedule")
    public PublishedScheduleService.PublishedScheduleView savePublishedSchedule(
            @RequestBody SavePublishedScheduleRequest request,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        LocalDate from = LocalDate.parse(request.periodFrom());
        LocalDate to = LocalDate.parse(request.periodTo());
        validateRange(from, to);
        PublishedScheduleService.PublishedScheduleView saved = publishedScheduleService.save(
                effectiveBranch, from, to, request.status(), request.entries(), authentication.getName());
        if ("PUBLISHED".equals(saved.status())) {
            String branchName = branchService.findNameById(effectiveBranch);
            lineNotifyService.pushToBranchSilently(effectiveBranch,
                    "【" + (branchName == null ? "" : branchName + " ") + "正式班表已發布】\n"
                            + "區間：" + from + " ～ " + to + "\n"
                            + "請各位同仁登入排班系統「我的正式班表」查看個人排班明細。");
        }
        return saved;
    }

    @GetMapping("/published-schedule.xlsx")
    public ResponseEntity<byte[]> exportOfficialSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        List<AvailabilityDtos.DayResponse> availability = service.findBetween(effectiveBranch, from, to);
        RosterScheduleDtos.ScheduleResponse schedule = publishedScheduleService.findForPeriod(effectiveBranch, from, to)
                .map(saved -> {
                    Map<String, RosterScheduleDtos.Employee> empMap = new LinkedHashMap<>();
                    availability.forEach(d -> empMap.putIfAbsent(d.employeeName(),
                            new RosterScheduleDtos.Employee(d.employeeName(), d.jobRole(), false)));
                    saved.entries().stream()
                            .filter(e -> e.assigned() && e.employeeName() != null && !e.employeeName().isBlank())
                            .forEach(e -> empMap.putIfAbsent(e.employeeName(),
                                    new RosterScheduleDtos.Employee(e.employeeName(), e.jobRole(), false)));
                    return new RosterScheduleDtos.ScheduleResponse(
                            saved.requiredSlots(), saved.assignedRequiredSlots(), saved.missingRequiredSlots(),
                            saved.entries(), List.copyOf(empMap.values()));
                })
                .orElseGet(() -> scheduleService.generate(effectiveBranch, from, to, availability));
        byte[] workbook = scheduleExcelExporter.create(schedule, availability, from, to, false, false);
        String branchPrefix = branchPrefix(effectiveBranch);
        String filename = branchPrefix + "正式班表-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(workbook);
    }

    @GetMapping("/daily-check.xlsx")
    public ResponseEntity<byte[]> exportDailyCheckSheet(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        List<AvailabilityDtos.DayResponse> availability = service.findBetween(effectiveBranch, from, to);
        RosterScheduleDtos.ScheduleResponse schedule = publishedScheduleService.findForPeriod(effectiveBranch, from, to)
                .map(saved -> new RosterScheduleDtos.ScheduleResponse(
                        saved.requiredSlots(), saved.assignedRequiredSlots(), saved.missingRequiredSlots(),
                        saved.entries(), List.of()))
                .orElseGet(() -> scheduleService.generate(effectiveBranch, from, to, availability));
        List<RosterScheduleDtos.Entry> combinedEntries = new ArrayList<>(schedule.entries());
        String currentBranchName = branchService.findNameById(effectiveBranch);
        publishedScheduleService.findIncomingSupport(effectiveBranch, currentBranchName, from, to)
                .forEach(item -> combinedEntries.add(new RosterScheduleDtos.Entry(
                        item.date(), item.shift(), item.jobRole(), item.start(), item.end(),
                        item.employeeName() + "（" + item.sourceBranch() + "）",
                        false, true, true, null)));
        RosterScheduleDtos.ScheduleResponse merged = new RosterScheduleDtos.ScheduleResponse(
                schedule.requiredSlots(), schedule.assignedRequiredSlots(), schedule.missingRequiredSlots(),
                combinedEntries, schedule.employees());
        byte[] workbook = dailyCheckSheetExcelExporter.create(merged, from, to);
        String filename = branchPrefix(effectiveBranch) + "每日管理檢查總表-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(workbook);
    }

    @GetMapping("/schedule")
    public RosterScheduleDtos.ScheduleResponse schedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        return scheduleService.generate(resolveBranchId(authentication, branchId), from, to);
    }

    @GetMapping("/schedule.xlsx")
    public ResponseEntity<byte[]> exportSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "true") boolean markPriority,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        List<AvailabilityDtos.DayResponse> availability = service.findBetween(effectiveBranch, from, to);
        RosterScheduleDtos.ScheduleResponse schedule = scheduleService.generate(effectiveBranch, from, to, availability);
        byte[] workbook = scheduleExcelExporter.create(schedule, availability, from, to, markPriority);
        String filename = branchPrefix(effectiveBranch) + "自動排班草案" + (markPriority ? "" : "-不標優先")
                + "-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(workbook);
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            Authentication authentication) {
        validateRange(from, to);
        Long effectiveBranch = resolveBranchId(authentication, branchId);
        byte[] workbook = excelExporter.create(service.findBetween(effectiveBranch, from, to), from, to);
        String filename = branchPrefix(effectiveBranch) + "排班可排時段-" + from.format(FILE_DATE) + "-" + to.format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(workbook);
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

    private String branchPrefix(Long branchId) {
        String name = branchService.findNameById(branchId);
        return name == null || name.isBlank() ? "" : name + "-";
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > RosterScheduleService.MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("查詢區間不可超過 " + RosterScheduleService.MAX_RANGE_DAYS + " 天");
        }
    }

    public record EmployeeListItem(String name, boolean priority, String priorityRole, Integer priorityRank,
                                   List<String> roles) { }

    public record PriorityUpdate(String employeeName, boolean prioritized, String priorityRole, Integer priorityRank) { }

    public record InviteCreateRequest(String employeeName, Integer validDays, Long branchId, String targetRole, Integer maxUses) { }

    public record LockCreateRequest(String periodFrom, String periodTo, String deadlineAt, String note) { }

    public record SavePublishedScheduleRequest(String periodFrom, String periodTo, String status,
                                               List<RosterScheduleDtos.Entry> entries) { }

    public record RenameUserRequest(String displayName) { }

    public record RosterNameRequest(String rosterName) { }

    public record RoleUpdateRequest(String role, Long branchId) { }

    public record CreateUserRequest(String username, String displayName, String rosterName, String password, String role, Long branchId) { }

    public record TransferBranchRequest(Long branchId) { }

    public record ActiveUpdateRequest(boolean active) { }

    public record ReviewRequest(String note) { }

    public record SpecialDateRequest(String specialDate, String dayMode, String label, Boolean global) { }

    public record BranchRequest(String name) { }
}
