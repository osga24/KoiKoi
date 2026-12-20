package koikoi.server.api;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import koikoi.core.exception.AuthException;
import koikoi.core.service.AuthService;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 信箱驗證碼登入（AUTH-01 ~ 03）與目前的登入狀態。登出由 Spring Security 處理（POST /api/auth/logout）。 */
@RestController
@RequestMapping("/api")
public class AuthApi {
    static final String PENDING_EMAIL = "loginEmail";

    private final AuthService auth;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AuthApi(AuthService auth) {
        this.auth = auth;
    }

    @GetMapping("/session")
    public SessionState session(User me, CsrfToken csrf) {
        // CSRF token 是延遲載入的，讀一次才會發出 XSRF-TOKEN cookie
        csrf.getToken();
        return new SessionState(me == null ? null : Me.of(me));
    }

    @PostMapping("/auth/code")
    public ResponseEntity<Void> requestCode(@RequestBody EmailRequest request, HttpSession session) {
        session.setAttribute(PENDING_EMAIL, auth.requestCode(request.email()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/verify")
    public Me verify(@RequestBody CodeRequest request, HttpServletRequest http, HttpServletResponse response) {
        HttpSession session = http.getSession(false);
        String email = session == null ? null : (String) session.getAttribute(PENDING_EMAIL);
        if (email == null) {
            throw new AuthException("請重新輸入信箱取得驗證碼");
        }
        User user = auth.verifyCode(email, request.code());
        session.removeAttribute(PENDING_EMAIL);
        // 登入成功更換 session ID，防止 session fixation
        http.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user.getId(), null, List.of()));
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, http, response);
        return Me.of(user);
    }

    /** 首次登入：姓名與個資告知同意。 */
    @PostMapping("/auth/welcome")
    public Me welcome(User me, @RequestBody WelcomeRequest request) {
        auth.completeWelcome(me, request.name(), request.consent());
        return Me.of(me);
    }

    public record EmailRequest(String email) {
    }

    public record CodeRequest(String code) {
    }

    public record WelcomeRequest(String name, boolean consent) {
    }

    public record SessionState(Me user) {
    }

    public record Me(String id, String email, String name, String studentId, boolean needsWelcome, boolean admin,
            List<MenuItem> menu, String avatarId, String bio, boolean publicProfile, String handle) {
        static Me of(User user) {
            return new Me(user.getId(), user.getEmail(), user.getName(),
                    user instanceof Student student ? student.getStudentId() : null, user.needsWelcome(),
                    user.isAdmin(),
                    user.getMenu().stream().map(m -> new MenuItem(m.name(), m.getLabel(), m.getPath())).toList(),
                    user.getAvatarId(), user.getBio(), user.isPublicProfile(), user.getHandle());
        }
    }

    public record MenuItem(String key, String label, String path) {
    }
}
