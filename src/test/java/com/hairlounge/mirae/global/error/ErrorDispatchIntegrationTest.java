package com.hairlounge.mirae.global.error;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.support.auth.TestSessions;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 내장 서버(Tomcat)의 error dispatch 흐름 통합 테스트. (T00-03)
 *
 * <p>없는 URL 은 컨트롤러를 거치지 않아 {@link GlobalExceptionHandler} 가 아닌 서블릿 오류 처리(/error)로 넘어간다.
 * 이 경로는 MockMvc 로 재현되지 않으므로 랜덤 포트로 서버를 띄워 JDK 내장 HttpClient 로 요청한다. (새 의존성 없음)</p>
 *
 * <p>인증 (T11-01~): 세션 저장소(PostgreSQL)에 로그인한 것과 같은 세션(보안 컨텍스트 + 사용자 색인)을 직접 만들고
 * 세션 쿠키 {@code MIRAE_SID} 로 요청한다 — 이 테스트의 관심사는 오류 처리라서 로그인 화면·CSRF 절차는 생략한다
 * (실제 로그인 흐름은 CsrfRealServerIntegrationTest). 만든 세션은 테스트 후 지운다. 로그인하지 않은 요청의 401·로그인 화면 이동도 함께 확인한다.</p>
 *
 * <p>DB: 앱 전체를 띄우므로 테스트용 embedded PostgreSQL 에 접속한다. (T00-04)</p>
 */
@UseEmbeddedPostgres
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorDispatchIntegrationTest {

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    /** 테스트용 로그인 세션 ID */
    private String sessionId;

    /** 로그인한 것과 같은 형태의 세션을 만든다 (인증은 세션의 보안 컨텍스트만 보므로 가상의 사용자 ID 사용) */
    @BeforeEach
    void login() {
        sessionId = createLoginSession(sessionRepository, new LoginUser(999L, "통합테스트", UserRole.USER));
    }

    @AfterEach
    void logout() {
        sessionRepository.deleteById(sessionId);
    }

    private static <S extends Session> String createLoginSession(FindByIndexNameSessionRepository<S> repository, LoginUser user) {
        S session = repository.createSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities())));
        session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, String.valueOf(user.userId()));
        repository.save(session);
        return session.getId();
    }

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    @DisplayName("없는 API 경로는 404 ProblemDetail(application/problem+json)로 응답한다")
    void unknownApiPathReturnsProblemDetail() throws Exception {
        HttpResponse<String> response = send("/api/v1/no-such-resources", "application/json");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(response.body())
                .contains("\"code\":\"RESOURCE_NOT_FOUND\"")
                .contains("\"instance\":\"/api/v1/no-such-resources\"");
    }

    @Test
    @DisplayName("error dispatch 를 거친 ProblemDetail 도 Content-Type 에 charset=UTF-8 을 명시해 한글이 깨지지 않는다")
    void errorDispatchResponseDeclaresUtf8Charset() throws Exception {
        // 회귀 방지: charset 이 없으면 브라우저가 인코딩을 추측해 한글 detail/title 이 깨진다.
        // error dispatch 에서는 인코딩 필터가 다시 실행되지 않으므로 GlobalErrorController 가 직접 지정해야 한다.
        HttpResponse<String> response = send("/api/v1/no-such-resources", "text/html");

        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type.toLowerCase()).contains("charset=utf-8"));
        assertThat(response.body())
                .contains("\"title\":\"대상 없음\"")
                .contains("\"detail\":\"요청한 대상을 찾을 수 없습니다.\"");
    }

    @Test
    @DisplayName("브라우저로 없는 API 경로를 열어도 JSON(ProblemDetail)으로 응답한다")
    void unknownApiPathFromBrowserIsStillJson() throws Exception {
        HttpResponse<String> response = send("/api/v1/no-such-resources", "text/html");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("\"code\":\"RESOURCE_NOT_FOUND\"");
    }

    @Test
    @DisplayName("없는 화면 경로는 404 공통 오류 페이지로 응답하고 Whitelabel 페이지는 나오지 않는다")
    void unknownScreenPathReturnsErrorPage() throws Exception {
        HttpResponse<String> response = send("/no-such-page", "text/html");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("text/html"));
        assertThat(response.body())
                .contains("요청한 대상을 찾을 수 없습니다.")
                .doesNotContain("Whitelabel");
    }

    @Test
    @DisplayName("실제 서버의 오류 페이지(error dispatch)에도 보안 헤더가 붙는다 (T00-06)")
    void errorPageHasSecurityHeaders() throws Exception {
        HttpResponse<String> response = send("/no-such-page", "text/html");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Security-Policy"))
                .hasValue("default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; "
                        + "connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'");
        assertThat(response.headers().firstValue("X-Frame-Options")).hasValue("DENY");
        assertThat(response.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        assertThat(response.headers().firstValue("Referrer-Policy")).hasValue("same-origin");
        // 오류 페이지도 공통 CSS 를 저장소 내부 경로로 불러온다 (인라인 스타일 없음)
        assertThat(response.body()).contains("href=\"/css/app.css\"");
    }

    @Test
    @DisplayName("로그인하지 않고 API 를 호출하면 401 ProblemDetail(UNAUTHORIZED)로 응답한다 (T01-04)")
    void anonymousApiRequestReturns401ProblemDetail() throws Exception {
        HttpResponse<String> response = sendAnonymous("/api/v1/no-such-resources", "application/json");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(response.body()).contains("\"code\":\"UNAUTHORIZED\"").contains("\"detail\":\"로그인이 필요합니다.\"");
    }

    @Test
    @DisplayName("로그인하지 않고 화면을 열면 로그인 화면으로 이동한다 (T01-04)")
    void anonymousScreenRequestRedirectsToLogin() throws Exception {
        HttpResponse<String> response = sendAnonymous("/dashboard", "text/html");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(
                location -> assertThat(location).endsWith("/login"));
    }

    @Test
    @DisplayName("DB 에서 지워진 세션의 쿠키(로그아웃·만료·강제 종료)는 401 로 거부한다 (T01-04 → T11-01)")
    void cookieWithoutSessionIsRejected() throws Exception {
        sessionRepository.deleteById(sessionId);

        HttpResponse<String> response = send("/api/v1/no-such-resources", "application/json");

        assertThat(response.statusCode()).isEqualTo(401);
    }

    /** 로그인한 사용자(세션 쿠키 — 값은 세션 ID 의 Base64)로 GET 요청을 보낸다. */
    private HttpResponse<String> send(String path, String accept) throws IOException, InterruptedException {
        String cookieValue = Base64.getEncoder().encodeToString(sessionId.getBytes(StandardCharsets.UTF_8));
        return client.send(request(path, accept)
                        .header("Cookie", TestSessions.SESSION_COOKIE + "=" + cookieValue).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /** 로그인하지 않은 GET 요청 */
    private HttpResponse<String> sendAnonymous(String path, String accept) throws IOException, InterruptedException {
        return client.send(request(path, accept).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpRequest.Builder request(String path, String accept) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Accept", accept)
                .GET();
    }
}
