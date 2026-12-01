package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.AfterEach;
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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CSRF 실제 서버 통합 테스트 — 브라우저와 같은 방식으로 CSRF 토큰을 받아 쓰는지 확인한다. (T01-04, ISMS W-3)
 *
 * <p><b>왜 실제 서버로 하나</b>: MockMvc 의 {@code csrf()} 도우미는 CSRF 저장소를 테스트용(세션 저장)으로 바꿔 끼우므로,
 * 실제 설정(쿠키 저장소)의 동작을 확인할 수 없다. 그래서 랜덤 포트로 서버를 띄워 JDK HttpClient 로 요청한다.</p>
 *
 * <p>흐름: 로그인 화면(GET /login) → 응답의 {@code XSRF-TOKEN} 쿠키 + 화면 {@code <meta name="_csrf">} 토큰 →
 * 둘을 함께 보내야 변경 요청(POST)이 통과한다. (api.js 가 하는 일과 같다)</p>
 */
@UseEmbeddedPostgres
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
class CsrfRealServerIntegrationTest {

    private static final Pattern META_TOKEN = Pattern.compile("<meta name=\"_csrf\" content=\"([^\"]+)\">");
    private static final Pattern META_HEADER = Pattern.compile("<meta name=\"_csrf_header\" content=\"([^\"]+)\">");
    private static final String LOGIN_BODY = "{\"loginId\":\"nosuchuser\",\"password\":\"Wrong#pass1\"}";

    @LocalServerPort
    private int port;

    @Autowired
    private StringRedisTemplate redis;

    private final HttpClient client = HttpClient.newHttpClient();

    @AfterEach
    void cleanUp() {
        // 실제 서버 요청은 127.0.0.1 에서 오므로 이 IP 의 로그인 요청 카운터를 지운다 (15번 DB)
        redis.delete("auth:login-rate:127.0.0.1");
    }

    @Test
    @DisplayName("로그인 화면은 CSRF 토큰을 HttpOnly·SameSite=Strict 쿠키(XSRF-TOKEN)로 주고, 화면 meta 에 토큰·헤더 이름(X-XSRF-TOKEN)을 넣는다. 서버 세션(JSESSIONID)은 없다")
    void loginPageIssuesCsrfCookieAndMeta() throws Exception {
        HttpResponse<String> page = get("/login");

        assertThat(page.statusCode()).isEqualTo(200);
        List<String> setCookies = page.headers().allValues("Set-Cookie");
        assertThat(setCookies).anySatisfy(cookie -> assertThat(cookie)
                .startsWith("XSRF-TOKEN=").contains("HttpOnly").contains("SameSite=Strict").contains("Path=/"));
        assertThat(setCookies).noneMatch(cookie -> cookie.startsWith("JSESSIONID"));
        assertThat(find(META_HEADER, page.body())).isEqualTo("X-XSRF-TOKEN");
        assertThat(find(META_TOKEN, page.body())).isNotBlank();
    }

    @Test
    @DisplayName("쿠키 + 화면 토큰을 함께 보내면 CSRF 검사를 통과한다 (없는 계정이라 로그인은 401 LOGIN_FAILED)")
    void validCsrfPasses() throws Exception {
        HttpResponse<String> page = get("/login");

        HttpResponse<String> response = postLogin(csrfCookie(page), find(META_HEADER, page.body()), find(META_TOKEN, page.body()));

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"LOGIN_FAILED\"");
    }

    @Test
    @DisplayName("CSRF 헤더 없이 보내면 403 ACCESS_DENIED (다른 사이트가 만든 요청 차단)")
    void missingHeaderIsRejected() throws Exception {
        HttpResponse<String> page = get("/login");

        HttpResponse<String> response = postLogin(csrfCookie(page), null, null);

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("\"code\":\"ACCESS_DENIED\"");
    }

    @Test
    @DisplayName("CSRF 쿠키 없이 헤더만 보내면 403 (토큰을 훔쳐도 쿠키가 없으면 실패)")
    void missingCookieIsRejected() throws Exception {
        HttpResponse<String> page = get("/login");

        HttpResponse<String> response = postLogin(null, find(META_HEADER, page.body()), find(META_TOKEN, page.body()));

        assertThat(response.statusCode()).isEqualTo(403);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(uri(path)).header("Accept", "text/html").GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postLogin(String cookie, String headerName, String token) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri("/api/v1/auth/sessions"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(LOGIN_BODY));
        if (cookie != null) {
            builder.header("Cookie", cookie);
        }
        if (headerName != null) {
            builder.header(headerName, token);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /** Set-Cookie 의 XSRF-TOKEN 값을 요청용 Cookie 헤더 형태로 */
    private static String csrfCookie(HttpResponse<String> page) {
        return page.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring(0, c.indexOf(';')))
                .findFirst().orElseThrow();
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static String find(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).as("화면에 %s 가 있어야 한다", pattern.pattern()).isTrue();
        return matcher.group(1);
    }
}
