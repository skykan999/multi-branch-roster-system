package tw.roster.app.controller;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.domain.AppUser;
import tw.roster.app.dto.AvailabilityDtos;
import tw.roster.app.service.AttendanceService;
import tw.roster.app.service.AvailabilityService;
import tw.roster.app.service.BranchService;
import tw.roster.app.service.LineNotifyService;
import tw.roster.app.service.PublishedScheduleService;
import tw.roster.app.service.RosterScheduleService;
import tw.roster.app.service.ShiftChangeRequestService;
import tw.roster.app.service.UserAccountService;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@RestController
@RequestMapping("/api")
public class AvailabilityController {
    private final AvailabilityService service;
    private final UserAccountService userAccountService;
    private final PublishedScheduleService publishedScheduleService;
    private final BranchService branchService;
    private final ShiftChangeRequestService shiftChangeRequestService;
    private final AttendanceService attendanceService;
    private final LineNotifyService lineNotifyService;

    public AvailabilityController(AvailabilityService service,
                                  UserAccountService userAccountService,
                                  PublishedScheduleService publishedScheduleService,
                                  BranchService branchService,
                                  ShiftChangeRequestService shiftChangeRequestService,
                                  AttendanceService attendanceService,
                                  LineNotifyService lineNotifyService) {
        this.service = service;
        this.userAccountService = userAccountService;
        this.publishedScheduleService = publishedScheduleService;
        this.branchService = branchService;
        this.shiftChangeRequestService = shiftChangeRequestService;
        this.attendanceService = attendanceService;
        this.lineNotifyService = lineNotifyService;
    }

    @PostMapping("/availability")
    @ResponseStatus(HttpStatus.CREATED)
    public AvailabilityDtos.SubmissionResponse submit(
            @Valid @RequestBody AvailabilityDtos.SubmissionRequest request,
            Authentication authentication) {
        AppUser user = requireUser(authentication);
        boolean isPrivileged = "ADMIN".equals(user.getRole()) || "MANAGER".equals(user.getRole());
        String effectiveName = isPrivileged && request.employeeName() != null && !request.employeeName().isBlank()
                ? request.employeeName().trim()
                : user.getEffectiveRosterName();
        Long branchId = user.getBranchId() != null ? user.getBranchId() : branchService.defaultBranchId();
        AvailabilityDtos.SubmissionRequest boundRequest = new AvailabilityDtos.SubmissionRequest(
                effectiveName, request.days());
        return new AvailabilityDtos.SubmissionResponse(service.save(boundRequest, isPrivileged, branchId));
    }

    @GetMapping("/availability/mine")
    public List<AvailabilityDtos.DayResponse> myAvailability(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        validateRange(from, to);
        AppUser user = requireUser(authentication);
        return service.findForEmployeeBetween(user.getEffectiveRosterName(), from, to);
    }

    @GetMapping("/availability/mine/latest")
    public AvailabilityService.LatestSubmission myLatestSubmission(Authentication authentication) {
        AppUser user = requireUser(authentication);
        return service.findLatestSubmissionForEmployee(user.getEffectiveRosterName());
    }

    @GetMapping("/schedule/mine")
    public List<PublishedScheduleService.MyShiftItem> myPublishedSchedule(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        validateRange(from, to);
        AppUser user = requireUser(authentication);
        return publishedScheduleService.findEmployeePublishedShifts(user.getEffectiveRosterName(), from, to);
    }

    @GetMapping("/shift-requests/mine")
    public List<ShiftChangeRequestService.RequestItem> myShiftRequests(Authentication authentication) {
        AppUser user = requireUser(authentication);
        return shiftChangeRequestService.listMine(user.getUsername());
    }

    @PostMapping("/shift-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftChangeRequestService.RequestItem createShiftRequest(
            @RequestBody ShiftChangeCreateRequest request,
            Authentication authentication) {
        AppUser user = requireUser(authentication);
        Long branchId = user.getBranchId() != null ? user.getBranchId() : branchService.defaultBranchId();
        LocalDate shiftDate = LocalDate.parse(request.shiftDate());
        ShiftChangeRequestService.RequestItem item = shiftChangeRequestService.submit(
                branchId, user.getUsername(), user.getEffectiveRosterName(),
                shiftDate, request.shiftLabel(), request.jobRole(),
                request.requestType(), request.targetEmployeeName(), request.reason());
        String typeLabel = "SWAP".equals(item.requestType())
                ? "換班（代班：" + item.targetEmployeeName() + "）" : "臨時請假";
        lineNotifyService.pushToBranchSilently(branchId,
                "【請假／換班申請通知】\n申請人：" + user.getEffectiveRosterName()
                        + "\n班次：" + item.shiftDate() + " " + item.shiftLabel() + "（" + item.jobRole() + "）"
                        + "\n類型：" + typeLabel + "\n原因：" + item.reason());
        return item;
    }

    @GetMapping("/attendance/mine")
    public AttendanceService.MyClockStatus myAttendance(Authentication authentication) {
        AppUser user = requireUser(authentication);
        return attendanceService.getMyStatus(user.getUsername());
    }

    @PostMapping("/attendance/clock-in")
    @ResponseStatus(HttpStatus.CREATED)
    public AttendanceService.AttendanceItem clockIn(@RequestBody(required = false) ClockNoteRequest request,
                                                    Authentication authentication) {
        AppUser user = requireUser(authentication);
        Long branchId = user.getBranchId() != null ? user.getBranchId() : branchService.defaultBranchId();
        return attendanceService.clockIn(branchId, user.getUsername(), user.getEffectiveRosterName(),
                request == null ? null : request.note());
    }

    @PostMapping("/attendance/clock-out")
    public AttendanceService.AttendanceItem clockOut(@RequestBody(required = false) ClockNoteRequest request,
                                                     Authentication authentication) {
        AppUser user = requireUser(authentication);
        return attendanceService.clockOut(user.getUsername(), request == null ? null : request.note());
    }

    public record ClockNoteRequest(String note) { }

    public record ShiftChangeCreateRequest(String shiftDate, String shiftLabel, String jobRole,
                                           String requestType, String targetEmployeeName, String reason) { }

    private AppUser requireUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new IllegalArgumentException("請先登入帳號");
        }
        return userAccountService.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("找不到對應的使用者帳號"));
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > RosterScheduleService.MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("查詢區間不可超過 " + RosterScheduleService.MAX_RANGE_DAYS + " 天");
        }
    }
}
