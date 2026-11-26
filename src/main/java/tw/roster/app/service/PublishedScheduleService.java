package tw.roster.app.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.PublishedSchedule;
import tw.roster.app.domain.PublishedScheduleEntry;
import tw.roster.app.domain.ScheduleAuditLog;
import tw.roster.app.dto.RosterScheduleDtos;
import tw.roster.app.repository.PublishedScheduleRepository;
import tw.roster.app.repository.ScheduleAuditLogRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class PublishedScheduleService {
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Set<String> VALID_STATUSES = Set.of("DRAFT", "PUBLISHED");
    private final PublishedScheduleRepository repository;
    private final ScheduleAuditLogRepository auditLogRepository;
    private final BranchService branchService;

    public PublishedScheduleService(PublishedScheduleRepository repository) {
        this(repository, null, null);
    }

    @Autowired
    public PublishedScheduleService(PublishedScheduleRepository repository,
                                    ScheduleAuditLogRepository auditLogRepository,
                                    BranchService branchService) {
        this.repository = repository;
        this.auditLogRepository = auditLogRepository;
        this.branchService = branchService;
    }

    @Transactional(readOnly = true)
    public Optional<PublishedScheduleView> findForPeriod(LocalDate from, LocalDate to) {
        return repository.findByPeriodFromAndPeriodTo(from, to).map(this::toView);
    }

    @Transactional(readOnly = true)
    public Optional<PublishedScheduleView> findForPeriod(Long branchId, LocalDate from, LocalDate to) {
        if (branchId == null) return findForPeriod(from, to);
        return repository.findByBranchIdAndPeriodFromAndPeriodTo(branchId, from, to).map(this::toView);
    }

    @Transactional
    public PublishedScheduleView save(LocalDate from, LocalDate to, String status,
                                      List<RosterScheduleDtos.Entry> entries, String managerUsername) {
        return save(null, from, to, status, entries, managerUsername);
    }

    @Transactional
    public PublishedScheduleView save(Long branchId, LocalDate from, LocalDate to, String status,
                                      List<RosterScheduleDtos.Entry> entries, String managerUsername) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("請確認排班區間日期");
        }
        String normalizedStatus = status == null ? "PUBLISHED" : status.trim().toUpperCase();
        if (!VALID_STATUSES.contains(normalizedStatus)) {
            throw new IllegalArgumentException("班表狀態僅支援 DRAFT 或 PUBLISHED");
        }
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("排班內容不可為空");
        }
        LocalDateTime now = LocalDateTime.now();
        Long effectiveBranch = branchId == null ? 1L : branchId;

        checkCrossBranchConflicts(effectiveBranch, from, to, entries);

        PublishedSchedule schedule = (branchId == null
                ? repository.findByPeriodFromAndPeriodTo(from, to)
                : repository.findByBranchIdAndPeriodFromAndPeriodTo(branchId, from, to))
                .orElseGet(() -> new PublishedSchedule(effectiveBranch, from, to, normalizedStatus, managerUsername, now));
        schedule.updateMeta(normalizedStatus, managerUsername, now);

        List<PublishedScheduleEntry> mapped = entries.stream()
                .map(entry -> new PublishedScheduleEntry(
                        entry.date(),
                        entry.shift(),
                        entry.jobRole(),
                        LocalTime.parse(entry.start()),
                        LocalTime.parse(entry.end()),
                        entry.employeeName() == null ? "" : entry.employeeName().trim(),
                        entry.supportBranch(),
                        entry.priority(),
                        entry.required(),
                        entry.assigned() && entry.employeeName() != null && !entry.employeeName().isBlank()))
                .toList();
        schedule.replaceEntries(mapped);
        PublishedScheduleView view = toView(repository.save(schedule));

        if (auditLogRepository != null) {
            String action = "PUBLISHED".equals(normalizedStatus) ? "PUBLISH" : "SAVE_DRAFT";
            String label = "PUBLISHED".equals(normalizedStatus) ? "正式發布班表" : "儲存班表草案";
            String summary = label + "（已排必要 " + view.assignedRequiredSlots() + "/" + view.requiredSlots()
                    + "，缺額 " + view.missingRequiredSlots() + "）";
            auditLogRepository.save(new ScheduleAuditLog(
                    effectiveBranch, from, to, managerUsername, action, summary, now));
        }
        return view;
    }

    private void checkCrossBranchConflicts(Long branchId, LocalDate from, LocalDate to,
                                           List<RosterScheduleDtos.Entry> entries) {
        List<PublishedSchedule> others = repository
                .findAllByPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(from, to);
        if (others == null || others.isEmpty()) return;

        for (RosterScheduleDtos.Entry incoming : entries) {
            if (!incoming.assigned() || incoming.employeeName() == null || incoming.employeeName().isBlank()) continue;
            String empName = incoming.employeeName().trim();
            int inStart = toMinutes(LocalTime.parse(incoming.start()), false);
            int inEnd = toMinutes(LocalTime.parse(incoming.end()), true);
            for (PublishedSchedule other : others) {
                if (branchId.equals(other.getBranchId())) continue;
                for (PublishedScheduleEntry existing : other.getEntries()) {
                    if (!existing.isAssigned()) continue;
                    if (!existing.getWorkDate().equals(incoming.date())) continue;
                    if (!empName.equalsIgnoreCase(existing.getEmployeeName())) continue;
                    int exStart = toMinutes(existing.getStartTime(), false);
                    int exEnd = toMinutes(existing.getEndTime(), true);
                    if (inStart < exEnd && exStart < inEnd) {
                        String otherBranch = branchService != null
                                ? branchService.findNameById(other.getBranchId())
                                : "分店#" + other.getBranchId();
                        throw new IllegalArgumentException("跨店撞班警告：「" + empName + "」於 " + incoming.date()
                                + " 已在「" + otherBranch + "」排班（"
                                + existing.getStartTime().format(HH_MM) + "–" + existing.getEndTime().format(HH_MM) + "）");
                    }
                }
            }
        }
    }

    private static int toMinutes(LocalTime time, boolean isEnd) {
        int m = time.getHour() * 60 + time.getMinute();
        if (isEnd && m == 0) return 1440;
        return m;
    }

    @Transactional(readOnly = true)
    public List<IncomingSupportItem> findIncomingSupport(Long targetBranchId, String targetBranchName,
                                                         LocalDate from, LocalDate to) {
        if (targetBranchName == null || targetBranchName.isBlank()) return List.of();
        String target = targetBranchName.trim();
        return repository.findAllByPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(from, to)
                .stream()
                .filter(s -> targetBranchId == null || !targetBranchId.equals(s.getBranchId()))
                .flatMap(s -> {
                    String sourceName = branchService != null
                            ? branchService.findNameById(s.getBranchId())
                            : "分店#" + s.getBranchId();
                    return s.getEntries().stream()
                            .filter(e -> e.isAssigned()
                                    && e.getSupportBranch() != null
                                    && target.equalsIgnoreCase(e.getSupportBranch().trim())
                                    && !e.getWorkDate().isBefore(from)
                                    && !e.getWorkDate().isAfter(to))
                            .map(e -> new IncomingSupportItem(
                                    e.getWorkDate(),
                                    e.getShiftLabel(),
                                    e.getJobRole(),
                                    e.getStartTime().format(HH_MM),
                                    e.getEndTime().format(HH_MM),
                                    e.getEmployeeName(),
                                    sourceName));
                })
                .sorted(Comparator.comparing(IncomingSupportItem::date).thenComparing(IncomingSupportItem::start))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AuditLogItem> listAuditLogs(Long branchId) {
        if (auditLogRepository == null || branchId == null) return List.of();
        return auditLogRepository.findTop30ByBranchIdOrderByCreatedAtDescIdDesc(branchId).stream()
                .map(l -> new AuditLogItem(l.getId(), l.getPeriodFrom().toString(), l.getPeriodTo().toString(),
                        l.getActorUsername(), l.getAction(), l.getSummary(), l.getCreatedAt().toString()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MyShiftItem> findEmployeePublishedShifts(String employeeName, LocalDate from, LocalDate to) {
        if (employeeName == null || employeeName.isBlank()) return List.of();
        String target = employeeName.trim();
        return repository.findAllByStatusAndPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(
                        "PUBLISHED", from, to).stream()
                .flatMap(schedule -> schedule.getEntries().stream())
                .filter(entry -> entry.isAssigned()
                        && target.equalsIgnoreCase(entry.getEmployeeName())
                        && !entry.getWorkDate().isBefore(from)
                        && !entry.getWorkDate().isAfter(to))
                .sorted(Comparator.comparing(PublishedScheduleEntry::getWorkDate)
                        .thenComparing(PublishedScheduleEntry::getStartTime))
                .map(entry -> new MyShiftItem(
                        entry.getWorkDate().toString(),
                        entry.getShiftLabel(),
                        entry.getJobRole(),
                        entry.getStartTime().format(HH_MM),
                        entry.getEndTime().format(HH_MM),
                        entry.getSupportBranch()))
                .toList();
    }

    private PublishedScheduleView toView(PublishedSchedule schedule) {
        List<RosterScheduleDtos.Entry> entries = schedule.getEntries().stream()
                .map(e -> new RosterScheduleDtos.Entry(
                        e.getWorkDate(),
                        e.getShiftLabel(),
                        e.getJobRole(),
                        e.getStartTime().format(HH_MM),
                        e.getEndTime().format(HH_MM),
                        e.getEmployeeName(),
                        e.isPriority(),
                        e.isRequired(),
                        e.isAssigned(),
                        e.getSupportBranch()))
                .toList();
        int required = (int) entries.stream().filter(RosterScheduleDtos.Entry::required).count();
        int assignedRequired = (int) entries.stream().filter(e -> e.required() && e.assigned()).count();
        return new PublishedScheduleView(
                schedule.getId(),
                schedule.getPeriodFrom().toString(),
                schedule.getPeriodTo().toString(),
                schedule.getStatus(),
                schedule.getUpdatedBy(),
                schedule.getUpdatedAt().toString(),
                required,
                assignedRequired,
                required - assignedRequired,
                entries);
    }

    public record PublishedScheduleView(Long id, String periodFrom, String periodTo, String status,
                                        String updatedBy, String updatedAt,
                                        int requiredSlots, int assignedRequiredSlots, int missingRequiredSlots,
                                        List<RosterScheduleDtos.Entry> entries) { }

    public record MyShiftItem(String date, String shift, String jobRole, String start, String end,
                              String supportBranch) { }

    public record IncomingSupportItem(LocalDate date, String shift, String jobRole, String start, String end,
                                      String employeeName, String sourceBranch) { }

    public record AuditLogItem(Long id, String periodFrom, String periodTo, String actorUsername,
                               String action, String summary, String createdAt) { }
}
