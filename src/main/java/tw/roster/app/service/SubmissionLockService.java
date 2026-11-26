package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.SubmissionLock;
import tw.roster.app.repository.SubmissionLockRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class SubmissionLockService {
    private static final DateTimeFormatter DISPLAY_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final SubmissionLockRepository repository;

    public SubmissionLockService(SubmissionLockRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<LockItem> listAll() {
        return listAll(null);
    }

    @Transactional(readOnly = true)
    public List<LockItem> listAll(Long branchId) {
        LocalDateTime now = LocalDateTime.now();
        List<SubmissionLock> locks = branchId == null
                ? repository.findAllByOrderByPeriodFromDescIdDesc()
                : repository.findAllByBranchIdOrderByPeriodFromDescIdDesc(branchId);
        return locks.stream().map(lock -> toItem(lock, now)).toList();
    }

    @Transactional(readOnly = true)
    public List<LockItem> listUpcoming() {
        return listUpcoming(null);
    }

    @Transactional(readOnly = true)
    public List<LockItem> listUpcoming(Long branchId) {
        LocalDateTime now = LocalDateTime.now();
        LocalDate cutoff = LocalDate.now().minusDays(15);
        List<SubmissionLock> locks = branchId == null
                ? repository.findAllByPeriodToGreaterThanEqualOrderByPeriodFromAsc(cutoff)
                : repository.findAllByBranchIdAndPeriodToGreaterThanEqualOrderByPeriodFromAsc(branchId, cutoff);
        return locks.stream().map(lock -> toItem(lock, now)).toList();
    }

    @Transactional
    public LockItem create(LocalDate from, LocalDate to, LocalDateTime deadlineAt,
                           String note, String managerUsername) {
        return create(1L, from, to, deadlineAt, note, managerUsername);
    }

    @Transactional
    public LockItem create(Long branchId, LocalDate from, LocalDate to, LocalDateTime deadlineAt,
                           String note, String managerUsername) {
        if (from == null || to == null || deadlineAt == null) {
            throw new IllegalArgumentException("請填寫完整的區間與截止時間");
        }
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("起始日期不可晚於結束日期");
        }
        String trimmedNote = note == null || note.isBlank() ? null : note.trim();
        SubmissionLock saved = repository.save(new SubmissionLock(
                branchId == null ? 1L : branchId, from, to, deadlineAt, trimmedNote, managerUsername, LocalDateTime.now()));
        return toItem(saved, LocalDateTime.now());
    }

    @Transactional
    public void delete(Long id) {
        delete(id, null, true);
    }

    @Transactional
    public void delete(Long id, Long actingBranchId, boolean isAdmin) {
        SubmissionLock lock = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到填報截止設定"));
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(lock.getBranchId()))) {
            throw new IllegalArgumentException("不可刪除其他分店的填報截止設定");
        }
        repository.delete(lock);
    }

    @Transactional(readOnly = true)
    public void assertDatesUnlocked(List<LocalDate> dates) {
        assertDatesUnlocked(null, dates);
    }

    @Transactional(readOnly = true)
    public void assertDatesUnlocked(Long branchId, List<LocalDate> dates) {
        if (dates == null || dates.isEmpty()) return;
        LocalDateTime now = LocalDateTime.now();
        List<SubmissionLock> locks = branchId == null
                ? repository.findAllByOrderByPeriodFromDescIdDesc()
                : repository.findAllByBranchIdOrderByPeriodFromDescIdDesc(branchId);
        for (LocalDate date : dates) {
            for (SubmissionLock lock : locks) {
                if (!date.isBefore(lock.getPeriodFrom()) && !date.isAfter(lock.getPeriodTo())
                        && lock.getDeadlineAt().isBefore(now)) {
                    throw new IllegalArgumentException(
                            "日期 " + date + " 已超過填報截止時間（" + lock.getDeadlineAt().format(DISPLAY_DT) + "），無法修改");
                }
            }
        }
    }

    private LockItem toItem(SubmissionLock lock, LocalDateTime now) {
        return new LockItem(
                lock.getId(),
                lock.getPeriodFrom().toString(),
                lock.getPeriodTo().toString(),
                lock.getDeadlineAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")),
                lock.getDeadlineAt().isBefore(now),
                lock.getNote(),
                lock.getUpdatedBy());
    }

    public record LockItem(Long id, String periodFrom, String periodTo, String deadlineAt,
                           boolean locked, String note, String updatedBy) { }
}
