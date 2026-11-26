package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.PublishedSchedule;
import tw.roster.app.domain.PublishedScheduleEntry;
import tw.roster.app.domain.ScheduleAuditLog;
import tw.roster.app.domain.ShiftChangeRequest;
import tw.roster.app.repository.PublishedScheduleRepository;
import tw.roster.app.repository.ScheduleAuditLogRepository;
import tw.roster.app.repository.ShiftChangeRequestRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ShiftChangeRequestService {
    private final ShiftChangeRequestRepository requestRepository;
    private final PublishedScheduleRepository scheduleRepository;
    private final ScheduleAuditLogRepository auditLogRepository;

    public ShiftChangeRequestService(ShiftChangeRequestRepository requestRepository,
                                     PublishedScheduleRepository scheduleRepository,
                                     ScheduleAuditLogRepository auditLogRepository) {
        this.requestRepository = requestRepository;
        this.scheduleRepository = scheduleRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public RequestItem submit(Long branchId, String username, String displayName,
                              LocalDate shiftDate, String shiftLabel, String jobRole,
                              String requestType, String targetEmployeeName, String reason) {
        if (shiftDate == null || shiftLabel == null || shiftLabel.isBlank() || jobRole == null || jobRole.isBlank()) {
            throw new IllegalArgumentException("請提供完整的班次日期、班別與職務");
        }
        String type = "SWAP".equalsIgnoreCase(requestType) ? "SWAP" : "LEAVE";
        String trimmedTarget = targetEmployeeName == null || targetEmployeeName.isBlank() ? null : targetEmployeeName.trim();
        if ("SWAP".equals(type) && trimmedTarget == null) {
            throw new IllegalArgumentException("申請換班／代班時請填寫代班同事姓名");
        }
        String trimmedReason = reason == null || reason.isBlank() ? "個人事由" : reason.trim();
        if (trimmedReason.length() > 300) {
            throw new IllegalArgumentException("原因說明不可超過 300 字");
        }
        ShiftChangeRequest saved = requestRepository.save(new ShiftChangeRequest(
                branchId == null ? 1L : branchId,
                username, displayName, shiftDate, shiftLabel.trim(), jobRole.trim(),
                type, trimmedTarget, trimmedReason, LocalDateTime.now()));
        return toItem(saved);
    }

    @Transactional(readOnly = true)
    public List<RequestItem> listMine(String username) {
        return requestRepository.findAllByRequesterUsernameOrderByCreatedAtDesc(username).stream()
                .map(this::toItem).toList();
    }

    @Transactional(readOnly = true)
    public List<RequestItem> listByBranch(Long branchId) {
        return requestRepository.findAllByBranchIdOrderByCreatedAtDesc(branchId).stream()
                .map(this::toItem).toList();
    }

    @Transactional
    public RequestItem review(Long id, boolean approve, String reviewNote,
                              String reviewerUsername, Long actingBranchId, boolean isAdmin) {
        ShiftChangeRequest req = requestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到請假／換班申請"));
        if (!isAdmin && (actingBranchId == null || !actingBranchId.equals(req.getBranchId()))) {
            throw new IllegalArgumentException("不可審核其他分店的申請");
        }
        if (!"PENDING".equals(req.getStatus())) {
            throw new IllegalArgumentException("此申請已經審核完成");
        }
        LocalDateTime now = LocalDateTime.now();
        String trimmedNote = reviewNote == null || reviewNote.isBlank() ? null : reviewNote.trim();
        req.review(approve ? "APPROVED" : "REJECTED", reviewerUsername, trimmedNote, now);
        requestRepository.save(req);

        if (approve) {
            applyApprovedRequestToSchedule(req, reviewerUsername, now);
        }
        return toItem(req);
    }

    private void applyApprovedRequestToSchedule(ShiftChangeRequest req, String reviewerUsername, LocalDateTime now) {
        List<PublishedSchedule> schedules = scheduleRepository
                .findAllByPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(
                        req.getShiftDate(), req.getShiftDate());
        for (PublishedSchedule schedule : schedules) {
            if (!req.getBranchId().equals(schedule.getBranchId())) continue;
            boolean updated = false;
            for (PublishedScheduleEntry entry : schedule.getEntries()) {
                if (entry.isAssigned()
                        && entry.getWorkDate().equals(req.getShiftDate())
                        && entry.getShiftLabel().equals(req.getShiftLabel())
                        && entry.getJobRole().equals(req.getJobRole())
                        && entry.getEmployeeName().equalsIgnoreCase(req.getRequesterName())) {
                    if ("SWAP".equals(req.getRequestType()) && req.getTargetEmployeeName() != null) {
                        entry.reassign(req.getTargetEmployeeName(), true);
                    } else {
                        entry.reassign("", false);
                    }
                    updated = true;
                    break;
                }
            }
            if (updated) {
                schedule.updateMeta(schedule.getStatus(), reviewerUsername, now);
                scheduleRepository.save(schedule);
                String action = "SWAP".equals(req.getRequestType()) ? "SWAP_APPROVED" : "LEAVE_APPROVED";
                String summary = "SWAP".equals(req.getRequestType())
                        ? "核准換班：" + req.getShiftDate() + " " + req.getShiftLabel() + " " + req.getJobRole()
                        + "（" + req.getRequesterName() + " → " + req.getTargetEmployeeName() + "）"
                        : "核准請假：" + req.getShiftDate() + " " + req.getShiftLabel() + " " + req.getJobRole()
                        + "（原 " + req.getRequesterName() + " 改為缺人）";
                auditLogRepository.save(new ScheduleAuditLog(
                        req.getBranchId(), schedule.getPeriodFrom(), schedule.getPeriodTo(),
                        reviewerUsername, action, summary, now));
            }
        }
    }

    private RequestItem toItem(ShiftChangeRequest r) {
        return new RequestItem(
                r.getId(), r.getBranchId(), r.getRequesterName(),
                r.getShiftDate().toString(), r.getShiftLabel(), r.getJobRole(),
                r.getRequestType(), r.getTargetEmployeeName(), r.getReason(),
                r.getStatus(), r.getReviewerUsername(), r.getReviewNote(),
                r.getCreatedAt().toString(), r.getReviewedAt() == null ? null : r.getReviewedAt().toString());
    }

    public record RequestItem(Long id, Long branchId, String requesterName, String shiftDate,
                              String shiftLabel, String jobRole, String requestType,
                              String targetEmployeeName, String reason, String status,
                              String reviewerUsername, String reviewNote,
                              String createdAt, String reviewedAt) { }
}
