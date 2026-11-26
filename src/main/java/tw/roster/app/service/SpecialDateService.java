package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.SpecialDate;
import tw.roster.app.repository.SpecialDateRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class SpecialDateService {
    private static final Set<String> VALID_MODES = Set.of("HOLIDAY", "CLOSED", "WEEKDAY");
    private final SpecialDateRepository repository;

    public SpecialDateService(SpecialDateRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<SpecialDateItem> listForBranch(Long branchId) {
        return repository.findAllByBranchIdIsNullOrBranchIdOrderBySpecialDateAsc(branchId).stream()
                .map(this::toItem)
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<LocalDate, String> resolveDayModes(Long branchId, LocalDate from, LocalDate to) {
        List<SpecialDate> rows = repository.findAllBySpecialDateBetweenOrderBySpecialDateAsc(from, to);
        Map<LocalDate, String> result = new HashMap<>();
        // Global rules first
        for (SpecialDate row : rows) {
            if (row.getBranchId() == null) {
                result.put(row.getSpecialDate(), row.getDayMode());
            }
        }
        // Branch-specific overrides global
        if (branchId != null) {
            for (SpecialDate row : rows) {
                if (branchId.equals(row.getBranchId())) {
                    result.put(row.getSpecialDate(), row.getDayMode());
                }
            }
        }
        return result;
    }

    @Transactional
    public SpecialDateItem upsert(Long branchId, boolean global, LocalDate date, String dayMode,
                                  String label, boolean isAdmin) {
        if (date == null) {
            throw new IllegalArgumentException("請選擇日期");
        }
        String mode = dayMode == null ? "" : dayMode.trim().toUpperCase();
        if (!VALID_MODES.contains(mode)) {
            throw new IllegalArgumentException("日期模式僅支援 HOLIDAY、CLOSED 或 WEEKDAY");
        }
        String trimmedLabel = label == null || label.isBlank()
                ? ("HOLIDAY".equals(mode) ? "國定假日" : ("CLOSED".equals(mode) ? "店休日" : "補班日"))
                : label.trim();
        if (trimmedLabel.length() > 100) {
            throw new IllegalArgumentException("名稱長度不可超過 100 字");
        }
        boolean effectiveGlobal = global && isAdmin;
        Long effectiveBranch = effectiveGlobal ? null : (branchId == null ? 1L : branchId);

        SpecialDate entity = (effectiveGlobal
                ? repository.findByBranchIdIsNullAndSpecialDate(date)
                : repository.findByBranchIdAndSpecialDate(effectiveBranch, date))
                .orElseGet(() -> new SpecialDate(effectiveBranch, date, mode, trimmedLabel, LocalDateTime.now()));
        entity.update(mode, trimmedLabel);
        return toItem(repository.save(entity));
    }

    @Transactional
    public void delete(Long id, Long actingBranchId, boolean isAdmin) {
        SpecialDate entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到特殊日期設定"));
        if (!isAdmin) {
            if (entity.getBranchId() == null) {
                throw new IllegalArgumentException("全公司通用假日僅限總部管理員刪除");
            }
            if (actingBranchId == null || !actingBranchId.equals(entity.getBranchId())) {
                throw new IllegalArgumentException("不可刪除其他分店的特殊日期設定");
            }
        }
        repository.delete(entity);
    }

    private SpecialDateItem toItem(SpecialDate s) {
        return new SpecialDateItem(s.getId(), s.getBranchId(), s.getBranchId() == null,
                s.getSpecialDate().toString(), s.getDayMode(), s.getLabel());
    }

    public record SpecialDateItem(Long id, Long branchId, boolean global,
                                  String specialDate, String dayMode, String label) { }
}
