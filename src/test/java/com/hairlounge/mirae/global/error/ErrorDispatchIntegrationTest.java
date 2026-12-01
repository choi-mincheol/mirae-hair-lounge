package com.hairlounge.mirae.global.error;

import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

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
 * <p>인증: SecurityConfig(T01-04) 전까지는 Spring Security 기본 설정(전체 인증 필요, HTTP Basic 허용)이므로
 * 테스트 전용 계정을 속성으로 지정해 Basic 인증으로 요청한다. 이 값은 테스트에서만 쓰는 가짜 값이다.
 * T01-01 부터 PasswordEncoder(BCrypt) 빈이 있어 기본 계정 비밀번호도 해시로 비교하므로, {@link #testUser} 에서
 * 테스트 비밀번호의 BCrypt 해시({bcrypt}...)를 만들어 주입한다. (테스트 속도를 위해 강도 4 — 검증은 해시에 담긴 강도로 수행)
 * T01-04 에서 인증 방식이 JWT 쿠키로 바뀌면 이 테스트의 인증 부분을 함께 수정한다.</p>
 *
 * <p>DB: 앱 전체를 띄우므로 테스트용 embedded PostgreSQL 에 접속한다. (T00-04)</p>
 */
@UseEmbeddedPostgres
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorDispatchIntegrationTest {

    static final String TEST_USER = "it-user";
    static final String TEST_PASSWORD = "it-only-dummy-password";

    /** 테스트 계정 주입 — 비밀번호는 실행할 때 해시로 만든다 (평문 비교 방식은 PasswordEncoder 가 받지 않음) */
    @DynamicPropertySource
    static void testUser(DynamicPropertyRegistry registry) {
        registry.add("spring.security.user.name", () -> TEST_USER);
        registry.add("spring.security.user.password",
                () -> "{bcrypt}" + new BCryptPasswordEncoder(4).encode(TEST_PASSWORD));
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

    /** 테스트 계정으로 Basic 인증을 붙여 GET 요청을 보낸다. */
    private HttpResponse<String> send(String path, String accept) throws IOException, InterruptedException {
        String credentials = Base64.getEncoder()
                .encodeToString((TEST_USER + ":" + TEST_PASSWORD).getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Authorization", "Basic " + credentials)
                .header("Accept", accept)
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
