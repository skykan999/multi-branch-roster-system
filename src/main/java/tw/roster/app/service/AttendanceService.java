package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.AttendanceRecord;
import tw.roster.app.dto.RosterScheduleDtos;
import tw.roster.app.repository.AttendanceRecordRepository;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AttendanceService {
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final AttendanceRecordRepository repository;
    private final PublishedScheduleService publishedScheduleService;
    private final SpecialDateService specialDateService;

    public AttendanceService(AttendanceRecordRepository repository,
                             PublishedScheduleService publishedScheduleService,
                             SpecialDateService specialDateService) {
        this.repository = repository;
        this.publishedScheduleService = publishedScheduleService;
        this.specialDateService = specialDateService;
    }

    @Transactional(readOnly = true)
    public MyClockStatus getMyStatus(String username) {
        AttendanceItem active = repository.findFirstByUsernameAndClockOutIsNullOrderByClockInDesc(username)
                .map(this::toItem).orElse(null);
        List<AttendanceItem> recent = repository.findTop30ByUsernameOrderByClockInDesc(username).stream()
                .map(this::toItem).toList();
        return new MyClockStatus(active != null, active, recent);
    }

    @Transactional
    public AttendanceItem clockIn(Long branchId, String username, String displayName, String note) {
        if (repository.findFirstByUsernameAndClockOutIsNullOrderByClockInDesc(username).isPresent()) {
            throw new IllegalArgumentException("您目前仍在上班中，請先打下班卡");
        }
        LocalDateTime now = LocalDateTime.now();
        String trimmedNote = note == null || note.isBlank() ? null : note.trim();
        if (trimmedNote != null && trimmedNote.length() > 255) {
            throw new IllegalArgumentException("備註不可超過 255 字");
        }
        AttendanceRecord saved = repository.save(new AttendanceRecord(
                branchId, username, displayName, now.toLocalDate(), now, trimmedNote, now));
        return toItem(saved);
    }

    @Transactional
    public AttendanceItem clockOut(String username, String note) {
        AttendanceRecord open = repository.findFirstByUsernameAndClockOutIsNullOrderByClockInDesc(username)
                .orElseThrow(() -> new IllegalArgumentException("目前沒有進行中的上班打卡紀錄"));
        open.clockOut(LocalDateTime.now(), note);
        return toItem(repository.save(open));
    }

    @Transactional(readOnly = true)
    public List<AttendanceItem> listForBranch(Long branchId, LocalDate from, LocalDate to) {
        return repository.findAllByBranchIdAndWorkDateBetweenOrderByWorkDateAscClockInAsc(branchId, from, to).stream()
                .map(this::toItem).toList();
    }

    @Transactional
    public AttendanceItem adjustRecord(Long id, LocalDateTime clockIn, LocalDateTime clockOut, String note,
                                       String managerUsername, Long actingBranchId, boolean isAdmin) {
        AttendanceRecord rec = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到打卡紀錄"));
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(rec.getBranchId()))) {
            throw new IllegalArgumentException("不可修改其他分店的打卡紀錄");
        }
        rec.adjust(clockIn, clockOut, note, managerUsername, LocalDateTime.now());
        return toItem(repository.save(rec));
    }

    @Transactional
    public AttendanceItem createManualRecord(Long branchId, String employeeName, LocalDateTime clockIn,
                                             LocalDateTime clockOut, String note, String managerUsername) {
        if (employeeName == null || employeeName.isBlank()) {
            throw new IllegalArgumentException("請輸入員工姓名");
        }
        if (clockIn == null) {
            throw new IllegalArgumentException("請輸入上班時間");
        }
        LocalDateTime now = LocalDateTime.now();
        AttendanceRecord rec = new AttendanceRecord(
                branchId, "manual", employeeName.trim(), clockIn.toLocalDate(), clockIn, note, now);
        rec.adjust(clockIn, clockOut, note, managerUsername, now);
        return toItem(repository.save(rec));
    }

    @Transactional(readOnly = true)
    public ReconciliationReport buildReconciliation(Long branchId, LocalDate from, LocalDate to) {
        List<AttendanceRecord> records = repository
                .findAllByBranchIdAndWorkDateBetweenOrderByWorkDateAscClockInAsc(branchId, from, to);
        List<RosterScheduleDtos.Entry> schedEntries = publishedScheduleService.findForPeriod(branchId, from, to)
                .map(PublishedScheduleService.PublishedScheduleView::entries)
                .orElse(List.of());
        Map<LocalDate, String> specialModes = specialDateService != null
                ? specialDateService.resolveDayModes(branchId, from, to) : Map.of();

        Map<String, List<RosterScheduleDtos.Entry>> schedByEmpDate = new HashMap<>();
        Map<String, List<AttendanceRecord>> attByEmpDate = new HashMap<>();
        Set<String> allEmployees = new HashSet<>();

        for (RosterScheduleDtos.Entry e : schedEntries) {
            if (!e.assigned() || e.employeeName() == null || e.employeeName().isBlank()) continue;
            if (e.date().isBefore(from) || e.date().isAfter(to)) continue;
            String name = e.employeeName().trim();
            allEmployees.add(name);
            schedByEmpDate.computeIfAbsent(name + "|" + e.date(), k -> new ArrayList<>()).add(e);
        }
        for (AttendanceRecord r : records) {
            String name = r.getEmployeeName().trim();
            allEmployees.add(name);
            attByEmpDate.computeIfAbsent(name + "|" + r.getWorkDate(), k -> new ArrayList<>()).add(r);
        }

        List<String> sortedEmps = allEmployees.stream()
                .sorted(String.CASE_INSENSITIVE_ORDER).toList();
        List<EmployeeSummary> summaries = new ArrayList<>();
        List<DailyDetail> details = new ArrayList<>();

        for (String emp : sortedEmps) {
            int schedDays = 0, schedMin = 0, actualDays = 0, actualMin = 0;
            int weekdayActualMin = 0, holidayActualMin = 0, supportMin = 0, openCount = 0;

            for (LocalDate d : from.datesUntil(to.plusDays(1)).toList()) {
                String key = emp + "|" + d;
                List<RosterScheduleDtos.Entry> daySched = schedByEmpDate.getOrDefault(key, List.of());
                List<AttendanceRecord> dayAtt = attByEmpDate.getOrDefault(key, List.of());
                if (daySched.isEmpty() && dayAtt.isEmpty()) continue;

                boolean holiday = isHoliday(d, specialModes);
                int dSchedMin = daySched.stream().mapToInt(e -> shiftMinutes(e.start(), e.end())).sum();
                int dSupportMin = daySched.stream()
                        .filter(e -> e.supportBranch() != null && !e.supportBranch().isBlank())
                        .mapToInt(e -> shiftMinutes(e.start(), e.end())).sum();
                int dActualMin = dayAtt.stream()
                        .mapToInt(r -> r.getWorkedMinutes() == null ? 0 : r.getWorkedMinutes()).sum();
                int dOpen = (int) dayAtt.stream().filter(r -> r.getClockOut() == null).count();

                if (!daySched.isEmpty()) schedDays++;
                if (!dayAtt.isEmpty()) actualDays++;
                schedMin += dSchedMin;
                actualMin += dActualMin;
                supportMin += dSupportMin;
                openCount += dOpen;
                if (holiday) holidayActualMin += dActualMin;
                else weekdayActualMin += dActualMin;

                String schedText = daySched.stream()
                        .map(e -> e.start() + "-" + e.end() + (e.supportBranch() != null ? "(" + e.supportBranch() + ")" : ""))
                        .reduce((a, b) -> a + "；" + b).orElse("—");
                String supportText = daySched.stream()
                        .map(RosterScheduleDtos.Entry::supportBranch)
                        .filter(s -> s != null && !s.isBlank())
                        .distinct().reduce((a, b) -> a + "、"+ b).orElse("");
                String inText = dayAtt.stream().map(r -> r.getClockIn().format(HH_MM))
                        .reduce((a, b) -> a + "；" + b).orElse("—");
                String outText = dayAtt.stream().map(r -> r.getClockOut() == null ? "未打下班卡" : r.getClockOut().format(HH_MM))
                        .reduce((a, b) -> a + "；" + b).orElse("—");
                String noteText = dayAtt.stream().map(AttendanceRecord::getNote)
                        .filter(s -> s != null && !s.isBlank())
                        .reduce((a, b) -> a + "；" + b).orElse("");
                String adjText = dayAtt.stream().map(AttendanceRecord::getAdjustedBy)
                        .filter(s -> s != null && !s.isBlank()).distinct()
                        .reduce((a, b) -> a + "," + b).orElse("");

                details.add(new DailyDetail(d.toString(), holiday ? "假日" : "平日", emp,
                        schedText, dSchedMin, supportText, inText, outText, dActualMin,
                        dActualMin - dSchedMin, noteText, adjText));
            }

            summaries.add(new EmployeeSummary(emp, schedDays, schedMin, actualDays, actualMin,
                    actualMin - schedMin, weekdayActualMin, holidayActualMin, supportMin, openCount));
        }

        details.sort(Comparator.comparing(DailyDetail::date).thenComparing(DailyDetail::employeeName));
        return new ReconciliationReport(from.toString(), to.toString(), summaries, details,
                records.stream().map(this::toItem).toList());
    }

    private boolean isHoliday(LocalDate d, Map<LocalDate, String> specialModes) {
        String mode = specialModes.get(d);
        if ("HOLIDAY".equals(mode)) return true;
        if ("WEEKDAY".equals(mode)) return false;
        return d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private int shiftMinutes(String start, String end) {
        LocalTime s = LocalTime.parse(start);
        LocalTime e = LocalTime.parse(end);
        int sm = s.getHour() * 60 + s.getMinute();
        int em = e.getHour() * 60 + e.getMinute();
        if (em == 0 && sm > 0) em = 1440;
        else if (em < sm) em += 1440;
        return Math.max(0, em - sm);
    }

    private AttendanceItem toItem(AttendanceRecord r) {
        return new AttendanceItem(
                r.getId(), r.getBranchId(), r.getEmployeeName(), r.getWorkDate().toString(),
                r.getClockIn().format(DT_FMT),
                r.getClockOut() == null ? null : r.getClockOut().format(DT_FMT),
                r.getWorkedMinutes(), r.getNote(), r.getAdjustedBy());
    }

    public record AttendanceItem(Long id, Long branchId, String employeeName, String workDate,
                                 String clockIn, String clockOut, Integer workedMinutes,
                                 String note, String adjustedBy) { }

    public record MyClockStatus(boolean clockedIn, AttendanceItem activeRecord, List<AttendanceItem> recentRecords) { }

    public record EmployeeSummary(String employeeName, int scheduledDays, int scheduledMinutes,
                                  int actualDays, int actualMinutes, int diffMinutes,
                                  int weekdayActualMinutes, int holidayActualMinutes,
                                  int supportMinutes, int openClockCount) { }

    public record DailyDetail(String date, String dayType, String employeeName, String scheduledShift,
                              int scheduledMinutes, String supportBranch, String clockIn, String clockOut,
                              int actualMinutes, int diffMinutes, String note, String adjustedBy) { }

    public record ReconciliationReport(String from, String to, List<EmployeeSummary> summaries,
                                       List<DailyDetail> details, List<AttendanceItem> records) { }
}
