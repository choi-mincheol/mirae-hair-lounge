package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 인증·인가 실패 응답. (T01-04, 설계: docs/02-architecture.md 5장 — T00-03 에서 넘어온 할 일)
 *
 * <table>
 *   <caption>응답 규칙 (API 와 화면 구분은 경로 /api/ 기준 — GlobalErrorController 와 같은 규칙)</caption>
 *   <tr><th>상황</th><th>API (/api/**)</th><th>화면</th></tr>
 *   <tr><td>로그인 안 함·토큰 만료·세션 없음</td><td>401 ProblemDetail {@code UNAUTHORIZED}</td><td>로그인 화면으로 이동 (302 /login)</td></tr>
 *   <tr><td>권한 없음·CSRF 토큰 없음/불일치</td><td>403 ProblemDetail {@code ACCESS_DENIED}</td><td>403 오류 페이지</td></tr>
 * </table>
 *
 * <p>ProblemDetail 은 MVC 와 같은 변환기({@link JacksonJsonHttpMessageConverter}, ProblemDetail 형식 지원)로 써서
 * 컨트롤러 오류 응답과 형식이 똑같다. (code·timestamp·errors 가 최상위 필드)</p>
 */
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(SecurityErrorHandler.class);

    private static final MediaType PROBLEM_JSON_UTF8 = new MediaType("application", "problem+json", StandardCharsets.UTF_8);

    /** 로그인 화면 */
    static final String LOGIN_PAGE = "/login";

    private final JacksonJsonHttpMessageConverter converter = new JacksonJsonHttpMessageConverter();

    /** 인증이 필요한데 로그인하지 않은 요청 */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        if (isApiRequest(request)) {
            writeProblem(request, response, ErrorCode.UNAUTHORIZED);
        } else {
            response.sendRedirect(LOGIN_PAGE);
        }
    }

    /** 로그인은 했지만 권한이 없거나 CSRF 검증에 실패한 요청 */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        log.debug("접근 거부: uri={}, reason={}", request.getRequestURI(), accessDeniedException.getClass().getSimpleName());
        if (isApiRequest(request)) {
            writeProblem(request, response, ErrorCode.ACCESS_DENIED);
        } else {
            // 서블릿 오류 처리(/error)로 넘겨 공통 403 오류 페이지를 보여 준다
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    /** ProblemDetail 응답을 쓴다 (PasswordChangeRequiredFilter 도 사용, T01-06) */
    public void writeProblem(HttpServletRequest request, HttpServletResponse response, ErrorCode errorCode)
            throws IOException {
        ProblemDetail body = ProblemDetailFactory.of(errorCode, request.getRequestURI());
        response.setStatus(errorCode.getStatus().value());
        converter.write(body, PROBLEM_JSON_UTF8, new ServletServerHttpResponse(response));
    }

    static boolean isApiRequest(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/api/");
    }
}
