package tw.roster.app.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.domain.AppUser;
import tw.roster.app.dto.ShiftRequirementDtos;
import tw.roster.app.service.BranchService;
import tw.roster.app.service.ShiftRequirementService;
import tw.roster.app.service.SpecialDateService;
import tw.roster.app.service.SubmissionLockService;
import tw.roster.app.service.UserAccountService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/public")
public class PublicConfigController {
    private final ShiftRequirementService shiftRequirementService;
    private final SubmissionLockService submissionLockService;
    private final UserAccountService userAccountService;
    private final BranchService branchService;
    private final SpecialDateService specialDateService;

    public PublicConfigController(ShiftRequirementService shiftRequirementService,
                                  SubmissionLockService submissionLockService,
                                  UserAccountService userAccountService,
                                  BranchService branchService,
                                  SpecialDateService specialDateService) {
        this.shiftRequirementService = shiftRequirementService;
        this.submissionLockService = submissionLockService;
        this.userAccountService = userAccountService;
        this.branchService = branchService;
        this.specialDateService = specialDateService;
    }

    @GetMapping("/shift-presets")
    public List<ShiftPreset> shiftPresets(Authentication authentication) {
        Long branchId = resolveBranchId(authentication);
        Map<String, ShiftPreset> unique = new LinkedHashMap<>();
        for (ShiftRequirementDtos.RuleItem rule : shiftRequirementService.findAll(branchId)) {
            String shift = rule.shiftLabel().equals("早班") ? "EARLY" : "EVENING";
            String prefix = rule.shiftLabel().equals("打烊") ? "打烊" : (shift.equals("EARLY") ? "早" : "晚");
            addPreset(unique, prefix, shift, rule.start(), rule.end());
            if (rule.altStart() != null && rule.altEnd() != null) {
                addPreset(unique, prefix, shift, rule.altStart(), rule.altEnd());
            }
        }
        return List.copyOf(unique.values());
    }

    @GetMapping("/locks")
    public List<SubmissionLockService.LockItem> locks(Authentication authentication) {
        return submissionLockService.listUpcoming(resolveBranchId(authentication));
    }

    @GetMapping("/special-dates")
    public List<SpecialDateService.SpecialDateItem> specialDates(Authentication authentication) {
        return specialDateService.listForBranch(resolveBranchId(authentication));
    }

    private Long resolveBranchId(Authentication authentication) {
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            Long userBranch = userAccountService.findByUsername(authentication.getName())
                    .map(AppUser::getBranchId).orElse(null);
            if (userBranch != null) return userBranch;
        }
        return branchService.defaultBranchId();
    }

    private void addPreset(Map<String, ShiftPreset> unique, String prefix, String shift, String start, String end) {
        String key = shift + "|" + start + "|" + end;
        if (!unique.containsKey(key)) {
            unique.put(key, new ShiftPreset(prefix + " " + compact(start) + "–" + compact(end), shift, start, end));
        }
    }

    private String compact(String hhmm) {
        if (hhmm == null || hhmm.length() < 5) return hhmm;
        if (hhmm.endsWith(":00")) return hhmm.substring(0, 2);
        if (hhmm.endsWith(":30")) return Integer.parseInt(hhmm.substring(0, 2)) + ".5";
        return hhmm;
    }

    public record ShiftPreset(String label, String shift, String start, String end) { }
}
