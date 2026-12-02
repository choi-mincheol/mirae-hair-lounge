package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.global.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 비밀번호 변경 강제 필터 — 첫 로그인·비밀번호 초기화 후에는 비밀번호를 바꾸기 전까지 다른 기능을 쓸 수 없게 한다.
 * (T01-06 — F-AUTH-06, ISMS A-6)
 *
 * <p>로그인 사용자의 토큰에 "비밀번호 변경 필요" 표시({@link LoginUser#mustChangePassword()})가 있으면:</p>
 * <ul>
 *   <li>허용: 비밀번호 변경 화면·API, 내 정보, 로그아웃, 토큰 확인, 정적 파일, 오류 처리</li>
 *   <li>그 밖의 API → 403 ProblemDetail {@code PASSWORD_CHANGE_REQUIRED} (화면 JS 는 이 코드를 받으면 변경 화면으로 이동)</li>
 *   <li>그 밖의 화면 → 비밀번호 변경 화면으로 이동</li>
 * </ul>
 *
 * <p>인증 필터 다음에 둔다 (누가 로그인했는지 알아야 하므로). 빈으로 등록하지 않는다.</p>
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    /** 비밀번호 변경 화면 */
    static final String PASSWORD_PAGE = "/my/password";

    /** 변경 전에도 허용하는 경로 (정확히 일치) */
    private static final List<String> ALLOWED_EXACT = List.of(
            PASSWORD_PAGE, "/api/v1/users/me", "/api/v1/users/me/password", "/api/v1/auth/sessions/current",
            "/logout", "/login", "/error", "/favicon.svg", "/favicon.ico");

    /** 변경 전에도 허용하는 경로 (접두어) — 정적 파일 */
    private static final List<String> ALLOWED_PREFIX = List.of("/css/", "/js/", "/images/");

    private final SecurityErrorHandler errorHandler;

    public PasswordChangeRequiredFilter(SecurityErrorHandler errorHandler) {
        this.errorHandler = errorHandler;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser user
                && user.mustChangePassword() && !isAllowed(request)) {
            if (SecurityErrorHandler.isApiRequest(request)) {
                errorHandler.writeProblem(request, response, ErrorCode.PASSWORD_CHANGE_REQUIRED);
            } else {
                response.sendRedirect(PASSWORD_PAGE);
            }
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean isAllowed(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return ALLOWED_EXACT.contains(path) || ALLOWED_PREFIX.stream().anyMatch(path::startsWith);
    }
}
