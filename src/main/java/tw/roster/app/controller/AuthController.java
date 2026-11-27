package tw.roster.app.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.domain.AppUser;
import tw.roster.app.service.BranchService;
import tw.roster.app.service.LoginAttemptService;
import tw.roster.app.service.UserAccountService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthenticationManager authenticationManager;
    private final UserAccountService userAccountService;
    private final LoginAttemptService loginAttemptService;
    private final BranchService branchService;
    private final HttpSessionSecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AuthController(AuthenticationManager authenticationManager,
                          UserAccountService userAccountService,
                          LoginAttemptService loginAttemptService,
                          BranchService branchService) {
        this.authenticationManager = authenticationManager;
        this.userAccountService = userAccountService;
        this.loginAttemptService = loginAttemptService;
        this.branchService = branchService;
    }

    @GetMapping("/me")
    public MeResponse me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            return new MeResponse(false, null, null, null, null, null);
        }
        AppUser user = userAccountService.findByUsername(authentication.getName()).orElse(null);
        if (user == null || !user.isActive()) {
            return new MeResponse(false, null, null, null, null, null);
        }
        return toMe(user);
    }

    private MeResponse toMe(AppUser user) {
        String branchName = branchService.findNameById(user.getBranchId());
        return new MeResponse(true, user.getUsername(), user.getEffectiveRosterName(), user.getRole(),
                user.getBranchId(), branchName);
    }

    @PostMapping("/login")
    public MeResponse login(@RequestBody LoginRequest request,
                            HttpServletRequest httpRequest,
                            HttpServletResponse httpResponse) {
        if (request == null || request.username() == null || request.password() == null) {
            throw new IllegalArgumentException("請輸入帳號與密碼");
        }
        String username = request.username().trim();
        String attemptKey = username.toLowerCase() + "|" + httpRequest.getRemoteAddr();
        loginAttemptService.checkAllowed(attemptKey);
        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, request.password()));
            loginAttemptService.recordSuccess(attemptKey);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(auth);
            SecurityContextHolder.setContext(context);
            contextRepository.saveContext(context, httpRequest, httpResponse);
            AppUser user = userAccountService.findByUsername(auth.getName())
                    .orElseThrow(() -> new IllegalArgumentException("帳號不存在"));
            return toMe(user);
        } catch (BadCredentialsException ex) {
            loginAttemptService.recordFailure(attemptKey);
            throw new IllegalArgumentException("帳號或密碼錯誤");
        }
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@RequestBody ChangePasswordRequest request, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            throw new IllegalArgumentException("請先登入帳號");
        }
        userAccountService.changeOwnPassword(
                authentication.getName(), request.currentPassword(), request.newPassword());
    }

    @GetMapping("/invite")
    public UserAccountService.InvitePreview previewInvite(@RequestParam String code) {
        return userAccountService.previewInvite(code);
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public MeResponse register(@RequestBody RegisterRequest request,
                               HttpServletRequest httpRequest,
                               HttpServletResponse httpResponse) {
        AppUser user = userAccountService.registerWithInvite(
                request.inviteCode(), request.username(), request.password(), request.displayName());
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(user.getUsername(), request.password()));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, httpRequest, httpResponse);
        return toMe(user);
    }

    public record LoginRequest(String username, String password) { }

    public record RegisterRequest(String inviteCode, String username, String password, String displayName) { }

    public record ChangePasswordRequest(String currentPassword, String newPassword) { }

    public record MeResponse(boolean authenticated, String username, String displayName, String role,
                             Long branchId, String branchName) { }
}
