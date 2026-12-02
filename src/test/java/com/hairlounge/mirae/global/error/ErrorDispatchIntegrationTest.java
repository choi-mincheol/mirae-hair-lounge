package com.hairlounge.mirae.global.error;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.LoginSession;
import com.hairlounge.mirae.domain.auth.service.SessionStore;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 내장 서버(Tomcat)의 error dispatch 흐름 통합 테스트. (T00-03)
 *
 * <p>없는 URL 은 컨트롤러를 거치지 않아 {@link GlobalExceptionHandler} 가 아닌 서블릿 오류 처리(/error)로 넘어간다.
 * 이 경로는 MockMvc 로 재현되지 않으므로 랜덤 포트로 서버를 띄워 JDK 내장 HttpClient 로 요청한다. (새 의존성 없음)</p>
 *
 * <p>인증 (T01-04~): 실제 로그인과 같은 방식으로 Access Token(JWT) 쿠키 + Redis 로그인 세션을 만들어 요청한다.
 * Redis 는 로컬 Redis 15번 DB 를 쓰고, 만든 세션 키는 테스트 후 지운다. 로그인하지 않은 요청의 401·로그인 화면 이동도 함께 확인한다.</p>
 *
 * <p>DB: 앱 전체를 띄우므로 테스트용 embedded PostgreSQL 에 접속한다. (T00-04)</p>
 */
@UseEmbeddedPostgres
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.data.redis.database=15")
class ErrorDispatchIntegrationTest {

    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private SessionStore sessionStore;
    @Autowired
    private StringRedisTemplate redis;

    /** 테스트용 로그인 세션 ID 와 Access Token 쿠키 */
    private final String sessionId = "it-" + UUID.randomUUID();
    private String accessToken;

    /** 실제 로그인과 같은 형태의 세션·토큰을 만든다 (DB 사용자 조회는 인증 필터가 하지 않으므로 가상의 사용자 ID 사용) */
    @BeforeEach
    void login() {
        sessionStore.create(new LoginSession(sessionId, 999L, UserRole.USER, "통합테스트", "rt-hash", Instant.now(), "127.0.0.1", "it"));
        accessToken = jwtProvider.createAccessToken(999L, UserRole.USER, sessionId, "통합테스트");
    }

    @AfterEach
    void logout() {
        redis.delete(java.util.List.of("auth:session:" + sessionId, "auth:user-sessions:999"));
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
    @DisplayName("로그인 세션이 없어진 토큰(로그아웃·유휴 만료)은 401 로 거부한다 (T01-04)")
    void tokenWithoutSessionIsRejected() throws Exception {
        redis.delete("auth:session:" + sessionId);

        HttpResponse<String> response = send("/api/v1/no-such-resources", "application/json");

        assertThat(response.statusCode()).isEqualTo(401);
    }

    /** 로그인한 사용자(Access Token 쿠키)로 GET 요청을 보낸다. */
    private HttpResponse<String> send(String path, String accept) throws IOException, InterruptedException {
        return client.send(request(path, accept)
                        .header("Cookie", AuthCookieWriter.ACCESS_TOKEN_COOKIE + "=" + accessToken).build(),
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
