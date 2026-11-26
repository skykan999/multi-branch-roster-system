package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.ShiftRequirement;
import tw.roster.app.dto.ShiftRequirementDtos;
import tw.roster.app.repository.ShiftRequirementRepository;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class ShiftRequirementService {
    private static final Set<String> DAY_TYPES = Set.of("WEEKDAY", "WEEKEND");
    private static final Set<String> SHIFT_LABELS = Set.of("早班", "晚班", "打烊");
    private static final Set<String> JOB_ROLES = Set.of("內場", "外場");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final ShiftRequirementRepository repository;

    public ShiftRequirementService(ShiftRequirementRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<ShiftRequirementDtos.RuleItem> findAll() {
        List<ShiftRequirement> saved = repository.findAllByOrderByDayTypeAscJobRoleAscSortOrderAscIdAsc();
        List<ShiftRequirement> source = saved.isEmpty() ? defaultEntities(1L) : saved;
        return source.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<ShiftRequirementDtos.RuleItem> findAll(Long branchId) {
        if (branchId == null) return findAll();
        List<ShiftRequirement> saved = repository.findAllByBranchIdOrderByDayTypeAscJobRoleAscSortOrderAscIdAsc(branchId);
        List<ShiftRequirement> source = saved.isEmpty() ? defaultEntities(branchId) : saved;
        return source.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<ShiftRequirement> findForDay(boolean weekend) {
        return findForDay(null, weekend);
    }

    @Transactional(readOnly = true)
    public List<ShiftRequirement> findForDay(Long branchId, boolean weekend) {
        String dayType = weekend ? "WEEKEND" : "WEEKDAY";
        List<ShiftRequirement> saved = branchId == null
                ? repository.findAllByDayTypeOrderByJobRoleAscSortOrderAscIdAsc(dayType)
                : repository.findAllByBranchIdAndDayTypeOrderByJobRoleAscSortOrderAscIdAsc(branchId, dayType);
        if (!saved.isEmpty()) {
            return saved;
        }
        return defaultEntities(branchId == null ? 1L : branchId).stream()
                .filter(rule -> rule.getDayType().equals(dayType))
                .toList();
    }

    @Transactional
    public List<ShiftRequirementDtos.RuleItem> replaceAll(List<ShiftRequirementDtos.RuleItem> items) {
        return replaceAll(null, items);
    }

    @Transactional
    public List<ShiftRequirementDtos.RuleItem> replaceAll(Long branchId, List<ShiftRequirementDtos.RuleItem> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("至少需要保留一筆班位規則");
        }
        Long effectiveBranch = branchId == null ? 1L : branchId;
        List<ShiftRequirement> entities = new ArrayList<>();
        int order = 1;
        for (ShiftRequirementDtos.RuleItem item : items) {
            String dayType = item.dayType() == null ? "" : item.dayType().trim();
            String shiftLabel = item.shiftLabel() == null ? "" : item.shiftLabel().trim();
            String jobRole = item.jobRole() == null ? "" : item.jobRole().trim();
            if (!DAY_TYPES.contains(dayType)) {
                throw new IllegalArgumentException("日別僅支援 WEEKDAY 或 WEEKEND");
            }
            if (!SHIFT_LABELS.contains(shiftLabel)) {
                throw new IllegalArgumentException("班別僅支援早班、晚班或打烊");
            }
            if (!JOB_ROLES.contains(jobRole)) {
                throw new IllegalArgumentException("職務僅支援內場或外場");
            }
            if (item.headcount() < 1 || item.headcount() > 30) {
                throw new IllegalArgumentException("人數需介於 1 到 30 之間");
            }
            LocalTime start = parseTime(item.start(), "開始時間");
            LocalTime end = parseTime(item.end(), "結束時間");
            if (start.equals(end)) {
                throw new IllegalArgumentException("班位開始與結束時間不可相同");
            }
            LocalTime altStart = null;
            LocalTime altEnd = null;
            boolean hasAltStart = item.altStart() != null && !item.altStart().isBlank();
            boolean hasAltEnd = item.altEnd() != null && !item.altEnd().isBlank();
            if (hasAltStart != hasAltEnd) {
                throw new IllegalArgumentException("替代時段的開始與結束時間需同時填寫或同時留空");
            }
            if (hasAltStart) {
                altStart = parseTime(item.altStart(), "替代開始時間");
                altEnd = parseTime(item.altEnd(), "替代結束時間");
                if (altStart.equals(altEnd)) {
                    throw new IllegalArgumentException("替代時段的開始與結束時間不可相同");
                }
            }
            entities.add(new ShiftRequirement(effectiveBranch, dayType, shiftLabel, jobRole, start, end,
                    altStart, altEnd, item.headcount(), item.required(), order++));
        }
        if (branchId == null) {
            repository.deleteAllInBatch();
        } else {
            repository.deleteAllByBranchId(branchId);
        }
        return repository.saveAll(entities).stream().map(this::toDto).toList();
    }

    @Transactional
    public List<ShiftRequirementDtos.RuleItem> resetDefaults() {
        return resetDefaults(null);
    }

    @Transactional
    public List<ShiftRequirementDtos.RuleItem> resetDefaults(Long branchId) {
        if (branchId == null) {
            repository.deleteAllInBatch();
            return repository.saveAll(defaultEntities(1L)).stream().map(this::toDto).toList();
        }
        repository.deleteAllByBranchId(branchId);
        return repository.saveAll(defaultEntities(branchId)).stream().map(this::toDto).toList();
    }

    private LocalTime parseTime(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("請填寫" + fieldName);
        }
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(fieldName + "格式不正確，請使用 HH:mm");
        }
    }

    private ShiftRequirementDtos.RuleItem toDto(ShiftRequirement entity) {
        return new ShiftRequirementDtos.RuleItem(
                entity.getId(),
                entity.getDayType(),
                entity.getShiftLabel(),
                entity.getJobRole(),
                entity.getStartTime().format(HH_MM),
                entity.getEndTime().format(HH_MM),
                entity.getAltStartTime() == null ? null : entity.getAltStartTime().format(HH_MM),
                entity.getAltEndTime() == null ? null : entity.getAltEndTime().format(HH_MM),
                entity.getHeadcount(),
                entity.isRequired());
    }

    public static List<ShiftRequirement> defaultEntities() {
        return defaultEntities(1L);
    }

    public static List<ShiftRequirement> defaultEntities(Long branchId) {
        List<ShiftRequirement> list = new ArrayList<>();
        for (String role : List.of("內場", "外場")) {
            list.add(rule(branchId, "WEEKDAY", "早班", role, "11:00", "15:00", null, null, 2, true, 1));
            list.add(rule(branchId, "WEEKDAY", "晚班", role, "17:00", "21:00", null, null, 1, true, 2));
            list.add(rule(branchId, "WEEKDAY", "晚班", role, "17:30", "21:00", null, null, 1, true, 3));
            list.add(rule(branchId, "WEEKDAY", "晚班", role, "18:00", "22:00", "18:00", "00:00", 1, true, 4));
            list.add(rule(branchId, "WEEKDAY", "打烊", role, "20:00", "00:00", "21:00", "00:00", 1, false, 5));

            list.add(rule(branchId, "WEEKEND", "早班", role, "11:00", "15:00", null, null, 2, true, 1));
            list.add(rule(branchId, "WEEKEND", "早班", role, "11:30", "15:00", null, null, 1, true, 2));
            list.add(rule(branchId, "WEEKEND", "早班", role, "12:00", "16:00", null, null, 1, true, 3));
            list.add(rule(branchId, "WEEKEND", "晚班", role, "16:00", "21:00", null, null, 1, true, 4));
            list.add(rule(branchId, "WEEKEND", "晚班", role, "17:00", "21:00", null, null, 1, true, 5));
            list.add(rule(branchId, "WEEKEND", "晚班", role, "17:30", "22:00", null, null, 1, true, 6));
            list.add(rule(branchId, "WEEKEND", "晚班", role, "18:00", "00:00", "18:00", "22:00", 1, true, 7));
            list.add(rule(branchId, "WEEKEND", "打烊", role, "20:00", "00:00", "21:00", "00:00", 1, false, 8));
        }
        return list;
    }

    private static ShiftRequirement rule(Long branchId, String dayType, String shiftLabel, String jobRole,
                                         String start, String end, String altStart, String altEnd,
                                         int headcount, boolean required, int sortOrder) {
        return new ShiftRequirement(branchId, dayType, shiftLabel, jobRole,
                LocalTime.parse(start), LocalTime.parse(end),
                altStart == null ? null : LocalTime.parse(altStart),
                altEnd == null ? null : LocalTime.parse(altEnd),
                headcount, required, sortOrder);
    }
}
