package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
 *
 * <p><b>로그인 후 흐름 (T01-04 버그 수정, 2026-12-02)</b>: 로그인 상태의 요청마다 CSRF 토큰이 교체되어, 화면을 연 뒤 다른 요청이
 * 오가면 비밀번호 변경·로그아웃이 403 이 되던 문제를 브라우저와 같은 쿠키 흐름으로 재현·확인한다.</p>
 */
@UseEmbeddedPostgres
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
class CsrfRealServerIntegrationTest {

    private static final Pattern META_TOKEN = Pattern.compile("<meta name=\"_csrf\" content=\"([^\"]+)\">");
    /** 화면 JS 의 파일 받기(api.download)가 보내는 Accept (T09-04) */
    private static final String CSV_ACCEPT = "text/csv, application/problem+json, application/json";
    private static final Pattern META_HEADER = Pattern.compile("<meta name=\"_csrf_header\" content=\"([^\"]+)\">");
    private static final String LOGIN_BODY = "{\"loginId\":\"nosuchuser\",\"password\":\"Wrong#pass1\"}";

    @LocalServerPort
    private int port;

    @Autowired
    private StringRedisTemplate redis;

    private final HttpClient client = HttpClient.newHttpClient();

    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private JdbcTemplate jdbc;

    /** 상품 화면 흐름 테스트가 만든 카테고리 코드 (끝나면 옵션·상품·카테고리를 지운다) */
    private final List<String> categoryCodes = new ArrayList<>();

    /** 거래처 화면 흐름 테스트가 쓴 지역명 (끝나면 그 지역의 거래처를 지운다) */
    private final List<String> customerRegions = new ArrayList<>();

    /** 로그인 흐름 테스트가 만든 Redis 키 (세션·사용자 세션 목록·블랙리스트) */
    private final List<String> redisKeys = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // 실제 서버 요청은 127.0.0.1 에서 오므로 이 IP 의 로그인 요청 카운터를 지운다 (15번 DB)
        redisKeys.add("auth:login-rate:127.0.0.1");
        redis.delete(redisKeys);
        for (String code : categoryCodes) {
            // 재고 행이 옵션을 가리키므로 먼저 지운다 (T05-01). 재고 이력은 앱 계정이 지울 수 없다 — 이 흐름은 이력을 만들지 않는다
            jdbc.update("DELETE FROM inventory WHERE sku_id IN (SELECT s.sku_id FROM product_sku s JOIN product p ON p.product_id = s.product_id "
                    + "JOIN product_category c ON c.category_id = p.category_id WHERE c.category_code = ?)", code);
            jdbc.update("DELETE FROM product_sku WHERE product_id IN (SELECT p.product_id FROM product p "
                    + "JOIN product_category c ON c.category_id = p.category_id WHERE c.category_code = ?)", code);
            jdbc.update("DELETE FROM product WHERE category_id IN (SELECT category_id FROM product_category WHERE category_code = ?)", code);
            jdbc.update("DELETE FROM product_category WHERE category_code = ?", code);
        }
        for (String region : customerRegions) {
            // 수금이 거래처를 가리키므로 먼저 지운다 (T09-01b — 수금 테이블은 앱 계정이 지울 수 있다. 감사 로그는 거래처를 FK 로 가리키지 않음)
            jdbc.update("DELETE FROM receipt WHERE customer_id IN (SELECT customer_id FROM customer WHERE region = ?)", region);
            jdbc.update("DELETE FROM customer WHERE region = ?", region);
        }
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

    // ===== 로그인 후 흐름 (T01-04 버그 수정) =====

    private static final String PASSWORD = "Init#pass2026";
    private static final Pattern FORM_CSRF = Pattern.compile("<input type=\"hidden\" name=\"_csrf\" value=\"([^\"]+)\"");

    @Test
    @DisplayName("로그인 후 일반 요청은 CSRF 쿠키를 바꾸지 않는다 (요청마다 교체하면 화면의 토큰이 낡아 403)")
    void authenticatedRequestsKeepCsrfToken() throws Exception {
        Browser browser = loggedInBrowser(false);
        browser.get("/dashboard");
        String tokenCookie = browser.cookie("XSRF-TOKEN");

        HttpResponse<String> me = browser.get("/api/v1/users/me");

        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.headers().allValues("Set-Cookie")).noneMatch(c -> c.startsWith("XSRF-TOKEN"));
        assertThat(browser.cookie("XSRF-TOKEN")).isEqualTo(tokenCookie);
    }

    @Test
    @DisplayName("비밀번호 변경 화면: 화면을 연 뒤 내 정보 조회가 오가도 [변경] 요청이 통과한다 (204) — 사용자 신고 버그 재현")
    void passwordChangeAfterOtherRequests() throws Exception {
        Browser browser = loggedInBrowser(true);
        HttpResponse<String> page = browser.get("/my/password");
        String metaToken = find(META_TOKEN, page.body());

        browser.get("/api/v1/users/me"); // password.js 가 화면을 열 때 하는 조회
        HttpResponse<String> put = browser.send("PUT", "/api/v1/users/me/password", "application/json",
                "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"Changed#pw2026\",\"newPasswordConfirm\":\"Changed#pw2026\"}",
                metaToken);

        assertThat(put.statusCode()).as(put.body()).isEqualTo(204);
    }

    @Test
    @DisplayName("로그아웃: 대시보드에서 서버 상태 조회가 오간 뒤 [로그아웃] 폼을 보내도 로그인 화면으로 이동한다 — 사용자 신고 버그 재현")
    void logoutAfterOtherRequests() throws Exception {
        Browser browser = loggedInBrowser(false);
        HttpResponse<String> dashboard = browser.get("/dashboard");
        String formToken = find(FORM_CSRF, dashboard.body());

        browser.get("/actuator/health"); // dashboard/index.js 가 화면을 열 때 하는 조회
        HttpResponse<String> logout = browser.send("POST", "/logout", "application/x-www-form-urlencoded",
                "_csrf=" + formToken, null);

        assertThat(logout.statusCode()).isEqualTo(302);
        assertThat(logout.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login?logout"));
    }

    @Test
    @DisplayName("로그인 성공 시에만 CSRF 토큰을 버린다 (토큰 고정 방어) — 실패한 로그인은 토큰 유지, 다음 화면은 새 토큰")
    void csrfTokenRotatesOnlyOnLoginSuccess() throws Exception {
        String loginId = createUser(false);
        Browser browser = new Browser();
        String metaToken = find(META_TOKEN, browser.get("/login").body());
        String before = browser.cookie("XSRF-TOKEN");

        HttpResponse<String> failed = browser.send("POST", "/api/v1/auth/sessions", "application/json",
                "{\"loginId\":\"" + loginId + "\",\"password\":\"Wrong#pw2026\"}", metaToken);
        assertThat(failed.statusCode()).isEqualTo(401);
        assertThat(browser.cookie("XSRF-TOKEN")).isEqualTo(before);

        HttpResponse<String> ok = browser.send("POST", "/api/v1/auth/sessions", "application/json",
                "{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}", metaToken);
        assertThat(ok.statusCode()).isEqualTo(201);
        assertThat(ok.headers().allValues("Set-Cookie")).anySatisfy(c -> assertThat(c).startsWith("XSRF-TOKEN=;"));
        trackSession(browser);

        browser.get("/dashboard");
        assertThat(browser.cookie("XSRF-TOKEN")).isNotNull().isNotEqualTo(before);
    }

    @Test
    @DisplayName("사용자 관리 화면(T02-03): 화면 → 내 정보·목록 조회 → 등록 201 → 비밀번호 초기화 200 → 수정 200 (화면의 토큰 하나로)")
    void userAdminPageFlow() throws Exception {
        Browser browser = loggedInBrowser(false, UserRole.ADMIN);
        HttpResponse<String> page = browser.get("/admin/users");
        assertThat(page.statusCode()).isEqualTo(200);
        String metaToken = find(META_TOKEN, page.body());

        // admin-users.js 가 화면을 열 때 하는 조회
        assertThat(browser.get("/api/v1/users/me").statusCode()).isEqualTo(200);
        assertThat(browser.get("/api/v1/users?inactiveDays=90&status=ACTIVE&size=1").statusCode()).isEqualTo(200);
        assertThat(browser.get("/api/v1/users?page=0&size=20").statusCode()).isEqualTo(200);

        String newLoginId = "cs" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        HttpResponse<String> created = browser.send("POST", "/api/v1/users", "application/json",
                "{\"loginId\":\"" + newLoginId + "\",\"userName\":\"화면등록\",\"role\":\"USER\"}", metaToken);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        assertThat(created.headers().firstValue("Cache-Control")).hasValueSatisfying(v -> assertThat(v).contains("no-store"));
        long newId = Long.parseLong(created.headers().firstValue("Location").orElseThrow().replaceAll(".*/", ""));
        redisKeys.add("auth:user-sessions:" + newId);

        HttpResponse<String> reset = browser.send("PUT", "/api/v1/users/" + newId + "/password", "application/json", "", metaToken);
        assertThat(reset.statusCode()).as(reset.body()).isEqualTo(200);
        HttpResponse<String> patch = browser.send("PATCH", "/api/v1/users/" + newId, "application/json",
                "{\"status\":\"DISABLED\"}", metaToken);
        assertThat(patch.statusCode()).as(patch.body()).isEqualTo(200);
        assertThat(patch.body()).contains("\"status\":\"DISABLED\"");
    }

    @Test
    @DisplayName("상품 화면(T03-04): 카테고리 화면 → 등록 201 → 상품 화면 → 목록 조회 → 상품 등록 201 → 옵션 추가 201·수정·판매중지·삭제 → 상품 삭제 204 (화면의 토큰 하나로) "
            + "/ CSV(T09-04b): 관리자 파일에는 매입가, 일반 사용자 파일에는 매입가 칸 없음 + 감사 로그 2건")
    void productPageFlow() throws Exception {
        Browser browser = loggedInBrowser(false, UserRole.ADMIN);

        // 카테고리 관리 화면: 목록 조회 → 등록
        HttpResponse<String> categoryPage = browser.get("/products/categories");
        assertThat(categoryPage.statusCode()).isEqualTo(200);
        String metaToken = find(META_TOKEN, categoryPage.body());
        assertThat(browser.get("/api/v1/product-categories").statusCode()).isEqualTo(200);
        String code = randomCategoryCode();
        categoryCodes.add(code);
        HttpResponse<String> category = browser.send("POST", "/api/v1/product-categories", "application/json",
                "{\"categoryCode\":\"" + code + "\",\"categoryName\":\"화면" + code + "\",\"sortOrder\":900}", metaToken);
        assertThat(category.statusCode()).as(category.body()).isEqualTo(201);
        long categoryId = Long.parseLong(category.headers().firstValue("Location").orElseThrow().replaceAll(".*/", ""));

        // 상품 화면으로 이동 (새 화면의 토큰) → products.js 가 여는 조회
        HttpResponse<String> productPage = browser.get("/products");
        assertThat(productPage.statusCode()).isEqualTo(200);
        metaToken = find(META_TOKEN, productPage.body());
        assertThat(browser.get("/api/v1/product-categories").statusCode()).isEqualTo(200);
        assertThat(browser.get("/api/v1/products?page=0&size=20").statusCode()).isEqualTo(200);

        // 등록 대화상자: 옵션 2개
        HttpResponse<String> created = browser.send("POST", "/api/v1/products", "application/json", """
                {"productCode":null,"categoryId":%d,"productName":"화면 염모제","brand":null,"spec":"80g","unit":"EA","memo":null,
                 "skus":[{"optionName":"6N","purchasePrice":5000,"salePrice":9000,"safetyStock":5},
                         {"optionName":"7N","purchasePrice":5000,"salePrice":9000,"safetyStock":0}]}""".formatted(categoryId), metaToken);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        String productPath = created.headers().firstValue("Location").orElseThrow().replaceAll("^https?://[^/]+", "");
        assertThat(created.body()).contains("\"skuCode\":\"" + code + "-0001-02\"");

        // CSV 다운로드 (T09-04b) — 관리자: 매입가 칸 있음 / 일반 사용자: 상품 화면 토큰으로, 매입가 칸 없음
        String productExport = "{\"categoryId\":%d,\"reason\":{\"type\":\"BACKUP\"}}".formatted(categoryId);
        HttpResponse<String> adminCsv = browser.send("POST", "/api/v1/product-exports", "application/json", productExport, metaToken, CSV_ACCEPT);
        assertThat(adminCsv.statusCode()).as(adminCsv.body()).isEqualTo(200);
        assertThat(adminCsv.body()).startsWith("\uFEFF카테고리,").contains(",안전재고,매입가\r\n")
                .contains(code + "-0001-01,6N,판매중,9000,5,5000\r\n").contains(code + "-0001-02,7N,판매중,9000,0,5000\r\n");
        Browser viewer = loggedInBrowser(false, UserRole.USER);
        String viewerToken = find(META_TOKEN, viewer.get("/products").body());
        HttpResponse<String> userCsv = viewer.send("POST", "/api/v1/product-exports", "application/json", productExport, viewerToken, CSV_ACCEPT);
        assertThat(userCsv.statusCode()).as(userCsv.body()).isEqualTo(200);
        assertThat(userCsv.body()).doesNotContain("매입가").contains(code + "-0001-01,6N,판매중,9000,5\r\n");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'DOWNLOAD' AND target_type = 'PRODUCT' "
                + "AND detail -> 'conditions' ->> 'categoryId' = ?", Integer.class, String.valueOf(categoryId))).isEqualTo(2);

        // 옵션 추가 → 수정(이름·가격·순서) → 판매중지 → 삭제
        HttpResponse<String> added = browser.send("POST", productPath + "/skus", "application/json",
                "{\"optionName\":\"8N\",\"purchasePrice\":5000,\"salePrice\":9500,\"safetyStock\":0}", metaToken);
        assertThat(added.statusCode()).as(added.body()).isEqualTo(201);
        String skuPath = added.headers().firstValue("Location").orElseThrow().replaceAll("^https?://[^/]+", "");
        HttpResponse<String> updated = browser.send("PUT", skuPath, "application/json",
                "{\"optionName\":\"8N\",\"purchasePrice\":5000,\"salePrice\":9900,\"safetyStock\":2,\"sortOrder\":2}", metaToken);
        assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
        assertThat(browser.send("PATCH", skuPath, "application/json", "{\"status\":\"STOPPED\"}", metaToken).statusCode())
                .isEqualTo(200);
        assertThat(browser.send("DELETE", skuPath, "application/json", "", metaToken).statusCode()).isEqualTo(204);

        // 상품 전체 판매중지 → 삭제
        assertThat(browser.send("PATCH", productPath, "application/json", "{\"status\":\"STOPPED\"}", metaToken).statusCode())
                .isEqualTo(200);
        assertThat(browser.send("DELETE", productPath, "application/json", "", metaToken).statusCode()).isEqualTo(204);
        assertThat(browser.get(productPath).statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("거래처 화면(T04-03): 일반 사용자 화면 → 목록 → 등록 201 → 상세·원문 조회 → 수정 200 / 관리자 화면 → 비활성 200 → 삭제 204 (각 화면의 토큰 하나로) "
            + "/ CSV(T09-04b): 일반 사용자 200, 대표자명·휴대폰 마스킹만(원문 없음) + 감사 로그 1건")
    void customerPageFlow() throws Exception {
        String region = "화면" + UUID.randomUUID().toString().substring(0, 8);
        customerRegions.add(region);

        // 일반 사용자: 거래처 화면 → customers.js 가 여는 목록 조회 → 등록 대화상자 → 상세 [보기] → 수정 대화상자
        Browser user = loggedInBrowser(false, UserRole.USER);
        HttpResponse<String> page = user.get("/customers");
        assertThat(page.statusCode()).isEqualTo(200);
        String metaToken = find(META_TOKEN, page.body());
        assertThat(user.get("/api/v1/customers?status=ACTIVE&page=0&size=20").statusCode()).isEqualTo(200);
        HttpResponse<String> created = user.send("POST", "/api/v1/customers", "application/json", """
                {"salonName":"화면 미용실","ownerName":"김민희","ownerPhone":"010-1234-5678","salonTel":"","businessNo":"",
                 "zipCode":"","address":"","addressDetail":"","region":"%s","memo":""}""".formatted(region), metaToken);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        String path = created.headers().firstValue("Location").orElseThrow().replaceAll("^https?://[^/]+", "");
        assertThat(user.get(path).body()).contains("010-****-5678");
        assertThat(user.get(path + "?unmask=true").body()).contains("010-1234-5678");
        HttpResponse<String> updated = user.send("PUT", path, "application/json", """
                {"salonName":"화면 미용실 2호점","ownerName":"김민희","ownerPhone":"010-1234-5678","salonTel":"031-123-4567",
                 "businessNo":"","zipCode":"","address":"","addressDetail":"","region":"%s","memo":""}""".formatted(region), metaToken);
        assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
        // CSV 다운로드 (T09-04b) — 일반 사용자, 화면 토큰. 개인정보는 마스킹 값만
        HttpResponse<String> csv = user.send("POST", "/api/v1/customer-exports", "application/json",
                "{\"region\":\"%s\",\"reason\":{\"type\":\"OTHER\",\"text\":\"거래처 점검\"}}".formatted(region), metaToken, CSV_ACCEPT);
        assertThat(csv.statusCode()).as(csv.body()).isEqualTo(200);
        assertThat(csv.body()).startsWith("\uFEFF거래처 코드,").contains(",화면 미용실 2호점,김*희,010-****-5678,031-123-4567,,")
                .doesNotContain("김민희").doesNotContain("010-1234-5678");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'DOWNLOAD' AND target_type = 'CUSTOMER' "
                + "AND detail -> 'conditions' ->> 'region' = ? AND detail ->> 'reason' = '기타: 거래처 점검'", Integer.class, region)).isEqualTo(1);
        // 일반 사용자는 비활성 불가 (URL 규칙)
        assertThat(user.send("PATCH", path, "application/json", "{\"status\":\"INACTIVE\"}", metaToken).statusCode()).isEqualTo(403);

        // 관리자: 거래처 화면 → 목록 → 비활성 → 거래 재개 → 삭제
        Browser admin = loggedInBrowser(false, UserRole.ADMIN);
        HttpResponse<String> adminPage = admin.get("/customers");
        assertThat(adminPage.body()).contains("id=\"customer-admin-mode\"");
        String adminToken = find(META_TOKEN, adminPage.body());
        assertThat(admin.get("/api/v1/customers?region=" + java.net.URLEncoder.encode(region, StandardCharsets.UTF_8)).statusCode())
                .isEqualTo(200);
        assertThat(admin.send("PATCH", path, "application/json", "{\"status\":\"INACTIVE\"}", adminToken).statusCode()).isEqualTo(200);
        assertThat(admin.send("PATCH", path, "application/json", "{\"status\":\"ACTIVE\"}", adminToken).statusCode()).isEqualTo(200);
        assertThat(admin.send("DELETE", path, "application/json", "", adminToken).statusCode()).isEqualTo(204);
        assertThat(admin.get(path).statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("미수금 화면 흐름(T09-01b): 일반 사용자 현황 화면 → 현황 조회 → 거래처 검색(거래중지 포함) → 수금 등록 201(화면 토큰) → 선수금 반영 → 수금 내역 화면·거래처 조회 → 삭제 403 / 관리자 내역 화면(삭제 표시) → 삭제 204 → 현황에서 빠짐 (CSRF 쿠키 유지)")
    void receivablePageFlow() throws Exception {
        String region = "수금화면" + UUID.randomUUID().toString().substring(0, 8);
        customerRegions.add(region);
        String salon = "수금화면" + UUID.randomUUID().toString().substring(0, 8);
        String customerCode = "C-" + (10000000 + java.util.concurrent.ThreadLocalRandom.current().nextInt(89999999));
        // 거래중지 거래처 — 판매 등록 검색에서는 빠지지만 수금은 받을 수 있다 (M08 결정 4)
        long customerId = jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name, region, status) VALUES (?, ?, ?, 'INACTIVE') "
                + "RETURNING customer_id", Long.class, customerCode, salon, region);
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).toString();

        // 일반 사용자: 미수금 화면 → receivables.js 가 여는 현황 조회 → [+ 수금 등록] 의 거래처 검색(상태 조건 없음) → 등록
        Browser user = loggedInBrowser(false, UserRole.USER);
        HttpResponse<String> page = user.get("/receivables");
        assertThat(page.statusCode()).isEqualTo(200);
        String pageToken = find(META_TOKEN, page.body());
        String cookieBefore = user.cookie("XSRF-TOKEN");
        assertThat(user.get("/api/v1/receivables?asOf=" + today + "&onlyOutstanding=true&sort=outstanding,desc&page=0&size=20").statusCode())
                .isEqualTo(200);
        assertThat(user.get("/api/v1/customers?size=10&keyword=" + customerCode).body()).contains(salon).contains("\"INACTIVE\"");
        HttpResponse<String> created = user.send("POST", "/api/v1/receipts", "application/json",
                "{\"customerId\":%d,\"receiptDate\":\"%s\",\"amount\":30000,\"method\":\"TRANSFER\",\"memo\":\"선입금\"}"
                        .formatted(customerId, today), pageToken);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        long receiptId = Long.parseLong(find(Pattern.compile("\"receiptId\":(\\d+)"), created.body()));
        // 판매 없이 받은 돈 → 잔액 -30,000 (선수금), '잔액 있는 거래처만' 에 보인다
        assertThat(user.get("/api/v1/receivables?onlyOutstanding=true&keyword=" + customerCode).body())
                .contains("\"outstanding\":-30000").contains(salon);

        // [내역] → 수금 내역 화면(거래처 하나) → receipts.js 의 조회 (기간 없음) — 일반 사용자는 삭제 표시 없음, 삭제 요청도 403
        HttpResponse<String> receiptsPage = user.get("/receipts?customerId=" + customerId);
        assertThat(receiptsPage.statusCode()).isEqualTo(200);
        assertThat(receiptsPage.body()).doesNotContain("receipt-admin-mode");
        assertThat(user.get("/api/v1/customers/" + customerId).statusCode()).isEqualTo(200);
        assertThat(user.get("/api/v1/receipts?customerId=" + customerId + "&sort=receiptDate,desc&page=0&size=20").body())
                .contains("\"amountTotal\":30000").contains("선입금");
        assertThat(user.send("DELETE", "/api/v1/receipts/" + receiptId, "application/json", "", find(META_TOKEN, receiptsPage.body()))
                .statusCode()).isEqualTo(403);
        assertThat(user.cookie("XSRF-TOKEN")).isEqualTo(cookieBefore);

        // 관리자: 수금 내역 화면(삭제 표시) → 삭제 204 → 다시 삭제 404 → 현황에서 빠짐 (판매·수금이 모두 없음)
        Browser admin = loggedInBrowser(false, UserRole.ADMIN);
        HttpResponse<String> adminPage = admin.get("/receipts?customerId=" + customerId);
        assertThat(adminPage.body()).contains("id=\"receipt-admin-mode\"");
        String adminToken = find(META_TOKEN, adminPage.body());
        assertThat(admin.send("DELETE", "/api/v1/receipts/" + receiptId, "application/json", "", adminToken).statusCode()).isEqualTo(204);
        assertThat(admin.send("DELETE", "/api/v1/receipts/" + receiptId, "application/json", "", adminToken).statusCode()).isEqualTo(404);
        assertThat(admin.get("/api/v1/receivables?onlyOutstanding=false&keyword=" + customerCode).body()).contains("\"totalElements\":0");
    }

    @Test
    @DisplayName("재고 화면 흐름(T05-04): 일반 사용자 현황 화면 → 목록 → 입고(화면 토큰) → 이력 화면·목록 / 조정·재고 금액 403 → 관리자 화면(조정·금액) → 재고 금액 → 조정 감소")
    void inventoryPageFlow() throws Exception {
        // 재고 이력은 지울 수 없어(앱 계정 권한) 이력이 걸린 옵션·상품도 지울 수 없다 → 뒷정리 목록에 넣지 않는 전용 카테고리로 격리
        String code = randomCategoryCode();
        long categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, code, "재고화면" + UUID.randomUUID());
        long productId = jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '재고화면상품') "
                + "RETURNING product_id", Long.class, code + "-0001", categoryId);
        long skuId = jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, sale_price, purchase_price) VALUES (?, ?, 9000, 5000) "
                + "RETURNING sku_id", Long.class, productId, code + "-0001");
        jdbc.update("INSERT INTO inventory (sku_id, quantity) VALUES (?, 0)", skuId);

        Browser user = loggedInBrowser(false, UserRole.USER);
        HttpResponse<String> page = user.get("/inventories");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).doesNotContain("adjust-dialog").doesNotContain("valuation-card");
        String metaToken = find(META_TOKEN, page.body());
        assertThat(user.get("/api/v1/inventories?keyword=" + code + "&sort=skuCode,asc&page=0&size=20").body()).contains(code + "-0001");
        HttpResponse<String> inbound = user.send("POST", "/api/v1/inventory-transactions", "application/json",
                "{\"skuId\":%d,\"txnType\":\"INBOUND\",\"quantity\":10,\"supplierName\":\"OO상사\",\"memo\":\"\"}".formatted(skuId), metaToken);
        assertThat(inbound.statusCode()).as(inbound.body()).isEqualTo(201);
        assertThat(user.get("/inventories/transactions?skuId=" + skuId).statusCode()).isEqualTo(200);
        assertThat(user.get("/api/v1/inventory-transactions?skuId=" + skuId + "&page=0&size=20").body()).contains("\"quantityAfter\":10");
        assertThat(user.send("POST", "/api/v1/inventory-transactions", "application/json",
                "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":1,\"reasonCode\":\"DAMAGED\"}".formatted(skuId), metaToken).statusCode())
                .isEqualTo(403);
        assertThat(user.get("/api/v1/inventory-valuations/current").statusCode()).isEqualTo(403);

        Browser admin = loggedInBrowser(false, UserRole.ADMIN);
        HttpResponse<String> adminPage = admin.get("/inventories");
        assertThat(adminPage.body()).contains("id=\"adjust-dialog\"").contains("id=\"valuation-card\"");
        String adminToken = find(META_TOKEN, adminPage.body());
        assertThat(admin.get("/api/v1/inventory-valuations/current").statusCode()).isEqualTo(200);
        HttpResponse<String> adjusted = admin.send("POST", "/api/v1/inventory-transactions", "application/json",
                "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":3,\"reasonCode\":\"DAMAGED\",\"memo\":\"파손\"}".formatted(skuId), adminToken);
        assertThat(adjusted.statusCode()).as(adjusted.body()).isEqualTo(201);
        assertThat(adjusted.body()).contains("\"quantityAfter\":7");
    }

    @Test
    @DisplayName("판매 화면 흐름(T06-04·05): 등록 화면 → 거래처·상품 검색 → 등록 201 → 상세 화면 → 수정 200 → 확정 200(재고 차감) → 명세서 화면 → 취소 200 (각 화면의 토큰 하나로) "
            + "/ 지난번 판매 단가(T09-07): 확정 전 없음 → 확정 후 그 단가·판매번호 → 취소 후 다시 없음 "
            + "/ CSV 다운로드(T09-04): 목록 화면 토큰으로 200 text/csv(BOM·그 판매 줄) + 감사 로그 DOWNLOAD 1건, CSRF 없으면 403·기록 없음")
    void salesPageFlow() throws Exception {
        // 판매·재고 이력은 지울 수 없어(재고 원장 권한) 거래처·옵션도 지울 수 없다 → 뒷정리 목록에 넣지 않는 전용 데이터로 격리
        String code = randomCategoryCode();
        String salon = "판매화면" + UUID.randomUUID().toString().substring(0, 8);
        String customerCode = "C-" + (10000000 + java.util.concurrent.ThreadLocalRandom.current().nextInt(89999999));
        long customerId = jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name, owner_name) VALUES (?, ?, '김판매') RETURNING customer_id",
                Long.class, customerCode, salon);
        long categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, code, "판매화면" + UUID.randomUUID());
        long productId = jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '판매화면상품') "
                + "RETURNING product_id", Long.class, code + "-0001", categoryId);
        long skuId = jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, sale_price) VALUES (?, ?, 9000) RETURNING sku_id",
                Long.class, productId, code + "-0001");
        jdbc.update("INSERT INTO inventory (sku_id, quantity) VALUES (?, 10)", skuId);

        Browser user = loggedInBrowser(false, UserRole.USER);
        HttpResponse<String> form = user.get("/sales-orders/new");
        assertThat(form.statusCode()).isEqualTo(200);
        String formToken = find(META_TOKEN, form.body());
        // 자동완성이 부르는 검색 두 가지 (거래중 거래처, 재고 현황 — 판매가 포함)
        assertThat(user.get("/api/v1/customers?status=ACTIVE&size=10&keyword=" + customerCode).body()).contains(salon);
        assertThat(user.get("/api/v1/inventories?size=15&keyword=" + code).body()).contains("\"salePrice\":9000");
        String lastPrices = "/api/v1/customers/" + customerId + "/last-sale-prices?skuIds=" + skuId;
        assertThat(user.get(lastPrices).body()).isEqualTo("[]"); // 판 적 없음
        HttpResponse<String> created = user.send("POST", "/api/v1/sales-orders", "application/json",
                "{\"customerId\":%d,\"orderDate\":\"%s\",\"items\":[{\"skuId\":%d,\"quantity\":2,\"unitPrice\":null}]}"
                        .formatted(customerId, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")), skuId), formToken);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        long orderId = Long.parseLong(find(Pattern.compile("\"orderId\":(\\d+)"), created.body()));

        HttpResponse<String> detail = user.get("/sales-orders/" + orderId);
        assertThat(detail.statusCode()).isEqualTo(200);
        String detailToken = find(META_TOKEN, detail.body());
        HttpResponse<String> updated = user.send("PUT", "/api/v1/sales-orders/" + orderId, "application/json",
                "{\"customerId\":%d,\"orderDate\":\"%s\",\"memo\":\"오후 납품\",\"items\":[{\"skuId\":%d,\"quantity\":3}]}"
                        .formatted(customerId, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")), skuId), detailToken);
        assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
        HttpResponse<String> confirmed = user.send("PATCH", "/api/v1/sales-orders/" + orderId, "application/json",
                "{\"status\":\"CONFIRMED\"}", detailToken);
        assertThat(confirmed.statusCode()).as(confirmed.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT quantity FROM inventory WHERE sku_id = ?", Integer.class, skuId)).isEqualTo(7);
        // 확정한 판매의 단가(비워서 판매가 9,000)가 지난번 판매 단가로 보인다 — 판매 등록 화면이 부르는 조회
        String orderNo = find(Pattern.compile("\"orderNo\":\"([^\"]+)\""), confirmed.body());
        assertThat(user.get(lastPrices).body()).contains("\"skuId\":" + skuId).contains("\"unitPrice\":9000").contains("\"orderNo\":\"" + orderNo + "\"");

        HttpResponse<String> statement = user.get("/sales-orders/" + orderId + "/statement");
        assertThat(statement.statusCode()).isEqualTo(200);
        assertThat(statement.body()).contains("거 래 명 세 서").contains(salon).contains("김판매").contains("판매화면상품").contains("27,000");

        HttpResponse<String> canceled = user.send("PATCH", "/api/v1/sales-orders/" + orderId, "application/json",
                "{\"status\":\"CANCELED\",\"cancelReason\":\"주문 취소\"}", detailToken);
        assertThat(canceled.statusCode()).as(canceled.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT quantity FROM inventory WHERE sku_id = ?", Integer.class, skuId)).isEqualTo(10);
        assertThat(user.get(lastPrices).body()).isEqualTo("[]"); // 취소한 판매는 기준에서 빠진다

        // CSV 다운로드 (T09-04) — 목록 화면을 연 토큰으로, 화면 JS(api.download)와 같은 Accept
        String listToken = find(META_TOKEN, user.get("/sales-orders").body());
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        String exportBody = "{\"customerId\":%d,\"from\":\"%s\",\"to\":\"%s\",\"reason\":{\"type\":\"TAX_REPORT\"}}"
                .formatted(customerId, today.minusDays(1), today.plusDays(1));
        String countSql = "SELECT count(*) FROM audit_log WHERE action = 'DOWNLOAD' AND target_type = 'SALES_ORDER' "
                + "AND detail -> 'conditions' ->> 'customerId' = ?";
        HttpResponse<String> noCsrf = user.send("POST", "/api/v1/sales-order-exports", "application/json", exportBody, null, CSV_ACCEPT);
        assertThat(noCsrf.statusCode()).isEqualTo(403);
        assertThat(jdbc.queryForObject(countSql, Integer.class, String.valueOf(customerId))).isZero();
        HttpResponse<String> csv = user.send("POST", "/api/v1/sales-order-exports", "application/json", exportBody, listToken, CSV_ACCEPT);
        assertThat(csv.statusCode()).as(csv.body()).isEqualTo(200);
        assertThat(csv.headers().firstValue("Content-Type")).hasValue("text/csv;charset=UTF-8");
        assertThat(csv.headers().firstValue("Content-Disposition").orElseThrow()).contains("attachment").contains("filename*=UTF-8''");
        assertThat(csv.headers().firstValue("X-Row-Count")).hasValue("1");
        assertThat(csv.body()).startsWith("\uFEFF판매일,판매번호,상태").contains(orderNo).contains(salon).contains(",취소,").contains(",27000,");
        assertThat(jdbc.queryForObject(countSql, Integer.class, String.valueOf(customerId))).isEqualTo(1);
    }

    @Test
    @DisplayName("대시보드 화면 흐름(T07-02·T09-03): 일반 사용자 화면 → 요약·일별 30일·상품/거래처 TOP5·재고 부족·재구매 알림·서버 상태 조회 200(관리자 칸 없음, CSRF 쿠키 유지) → 카드 이동 목록 200 / 관리자 화면·요약에는 계정 점검 칸")
    void dashboardPageFlow() throws Exception {
        // 대시보드는 조회만 한다 (변경 요청 없음) — 화면을 연 쿠키로 화면 JS 가 부르는 조회가 모두 통과하는지, 관리자 칸이 역할별인지 확인
        Browser user = loggedInBrowser(false, UserRole.USER);
        HttpResponse<String> page = user.get("/dashboard");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("id=\"daily-chart\"").contains("id=\"repurchase-list\"").doesNotContain("id=\"admin-todo\"");
        String csrfBefore = user.cookie("XSRF-TOKEN");

        HttpResponse<String> summary = user.get("/api/v1/dashboard-summaries/current");
        assertThat(summary.statusCode()).as(summary.body()).isEqualTo(200);
        assertThat(summary.body()).contains("\"lowStockCount\"").doesNotContain("lockedUserCount").doesNotContain("inactiveUserCount");
        java.time.LocalDate to = java.time.LocalDate.parse(find(Pattern.compile("\"baseDate\":\"([0-9-]+)\""), summary.body()));
        HttpResponse<String> daily = user.get("/api/v1/sales-statistics?groupBy=day&from=" + to.minusDays(29) + "&to=" + to);
        assertThat(daily.statusCode()).as(daily.body()).isEqualTo(200);
        assertThat(Pattern.compile("\"key\":").matcher(daily.body()).results().count()).isEqualTo(30);
        assertThat(user.get("/api/v1/sales-statistics?groupBy=product").statusCode()).isEqualTo(200);
        assertThat(user.get("/api/v1/sales-statistics?groupBy=customer").statusCode()).isEqualTo(200);
        assertThat(user.get("/api/v1/inventories?belowSafety=true&sort=quantity,asc&page=0&size=10").statusCode()).isEqualTo(200);
        // 재구매 알림 (T09-03) — 기준일은 요약과 같은 한국 날짜, 계산 기간은 6개월 전부터
        HttpResponse<String> reminders = user.get("/api/v1/repurchase-reminders");
        assertThat(reminders.statusCode()).as(reminders.body()).isEqualTo(200);
        assertThat(reminders.body()).contains("\"baseDate\":\"" + to + "\"").contains("\"fromDate\":\"" + to.minusMonths(6) + "\"")
                .contains("\"totalCount\"").contains("\"content\":[");
        assertThat(user.get("/actuator/health").statusCode()).isIn(200, 503);
        assertThat(user.cookie("XSRF-TOKEN")).isEqualTo(csrfBefore);
        // 카드를 눌러 가는 목록 화면
        assertThat(user.get("/sales-orders?status=DRAFT").statusCode()).isEqualTo(200);
        assertThat(user.get("/inventories?belowSafety=true").statusCode()).isEqualTo(200);
        assertThat(user.get("/sales-orders?customerId=1").statusCode()).isEqualTo(200);   // 재구매 알림의 상호 → 그 거래처 판매 목록

        Browser admin = loggedInBrowser(false, UserRole.ADMIN);
        assertThat(admin.get("/dashboard").body()).contains("id=\"admin-todo\"");
        assertThat(admin.get("/api/v1/dashboard-summaries/current").body()).contains("\"lockedUserCount\"").contains("\"inactiveUserCount\"");
    }

    @Test
    @DisplayName("감사 로그 화면(T08-02, 실제 서버): 관리자 → 화면 → 기본 조회(최근 7일)·조건 조회 200 → CSRF 쿠키 그대로 / 일반 사용자 화면·API 403")
    void auditLogPageFlow() throws Exception {
        // 감사 로그 화면은 조회만 한다 (변경 요청 없음) — 화면을 연 쿠키로 화면 JS 가 부르는 조회가 통과하는지 확인
        Browser admin = loggedInBrowser(false, UserRole.ADMIN);
        HttpResponse<String> page = admin.get("/admin/audit-logs");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("id=\"audit-rows\"").contains("<dialog id=\"audit-detail-dialog\"");
        String csrfBefore = admin.cookie("XSRF-TOKEN");

        HttpResponse<String> list = admin.get("/api/v1/audit-logs?page=0&size=20");
        assertThat(list.statusCode()).as(list.body()).isEqualTo(200);
        assertThat(list.body()).contains("\"content\"").contains("\"totalElements\"");
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        HttpResponse<String> filtered = admin.get("/api/v1/audit-logs?from=" + today.minusDays(6) + "&to=" + today
                + "&action=CHANGE_ROLE&targetType=USER&page=0&size=20");
        assertThat(filtered.statusCode()).as(filtered.body()).isEqualTo(200);
        assertThat(admin.cookie("XSRF-TOKEN")).isEqualTo(csrfBefore);

        Browser user = loggedInBrowser(false, UserRole.USER);
        assertThat(user.get("/admin/audit-logs").statusCode()).isEqualTo(403);
        assertThat(user.get("/api/v1/audit-logs").statusCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("접속 기록 화면(T08-02b, 실제 서버): 실패 50건 → 관리자 화면 → 반복 실패에 그 아이디(가림)·목록 조회 200 → CSRF 쿠키 그대로 / 일반 사용자 403")
    void loginHistoryPageFlow() throws Exception {
        // 실패 기록은 DB 에 직접 넣는다 — 실제 로그인 실패를 5번 보내면 같은 IP 의 분당 로그인 요청 제한(20회)을
        // 이 클래스의 다른 로그인과 함께 넘을 수 있어서 (흐름 검증 대상은 화면 → 조회의 CSRF·권한).
        // 50건 — 반복 실패는 실패 많은 순 최대 20개라, 다른 테스트의 실패 기록보다 앞에 오도록
        String unknownId = "lh" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        for (int i = 0; i < 50; i++) {
            jdbc.update("INSERT INTO login_history (user_id, login_id, event_type, fail_reason, client_ip) "
                    + "VALUES (NULL, ?, 'LOGIN_FAIL', 'BAD_CREDENTIALS', '10.9.9.9')", unknownId);
        }

        Browser admin = loggedInBrowser(false, UserRole.ADMIN);
        HttpResponse<String> page = admin.get("/admin/login-histories");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("id=\"repeated-rows\"").contains("id=\"login-rows\"");
        String csrfBefore = admin.cookie("XSRF-TOKEN");

        HttpResponse<String> repeated = admin.get("/api/v1/login-histories/repeated-failures");
        assertThat(repeated.statusCode()).as(repeated.body()).isEqualTo(200);
        // 없는 아이디라 가린 값만 (원문은 응답에 없음)
        assertThat(repeated.body()).contains("\"loginId\":\"" + unknownId.substring(0, 2) + "****\"").doesNotContain(unknownId);

        HttpResponse<String> list = admin.get("/api/v1/login-histories?loginId=" + unknownId + "&eventType=LOGIN_FAIL&clientIp=10.9.9.9&page=0&size=20");
        assertThat(list.statusCode()).as(list.body()).isEqualTo(200);
        assertThat(list.body()).contains("\"totalElements\":50").doesNotContain(unknownId);
        assertThat(admin.cookie("XSRF-TOKEN")).isEqualTo(csrfBefore);

        Browser user = loggedInBrowser(false, UserRole.USER);
        assertThat(user.get("/admin/login-histories").statusCode()).isEqualTo(403);
        assertThat(user.get("/api/v1/login-histories/repeated-failures").statusCode()).isEqualTo(403);
    }

    /** 영문 대문자 5자 카테고리 코드 (기본 카테고리는 3자라 겹치지 않음) */
    private static String randomCategoryCode() {
        StringBuilder code = new StringBuilder("Z");
        java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 4; i++) {
            code.append((char) ('A' + random.nextInt(26)));
        }
        return code.toString();
    }

    /** 로그인까지 마친 브라우저 (일반 사용자) */
    private Browser loggedInBrowser(boolean mustChangePassword) throws Exception {
        return loggedInBrowser(mustChangePassword, UserRole.USER);
    }

    /** 로그인까지 마친 브라우저 */
    private Browser loggedInBrowser(boolean mustChangePassword, UserRole role) throws Exception {
        String loginId = createUser(mustChangePassword, role);
        Browser browser = new Browser();
        String metaToken = find(META_TOKEN, browser.get("/login").body());
        HttpResponse<String> login = browser.send("POST", "/api/v1/auth/sessions", "application/json",
                "{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}", metaToken);
        assertThat(login.statusCode()).as(login.body()).isEqualTo(201);
        trackSession(browser);
        return browser;
    }

    private String createUser(boolean mustChangePassword) {
        return createUser(mustChangePassword, UserRole.USER);
    }

    private String createUser(boolean mustChangePassword, UserRole role) {
        String loginId = "cs" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "CSRF테스트", role,
                mustChangePassword, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    /** 로그인으로 생긴 세션 키와 (로그아웃 시 생길) 블랙리스트 키를 정리 대상에 넣는다 */
    private void trackSession(Browser browser) {
        var claims = jwtProvider.parse(browser.cookie("MIRAE_AT"));
        redisKeys.add("auth:session:" + claims.sessionId());
        redisKeys.add("auth:blacklist:" + claims.tokenId());
    }

    /** 쿠키를 저장·전송하는 브라우저 흉내 (리다이렉트는 따라가지 않음) */
    private final class Browser {
        private final CookieManager cookies = new CookieManager();
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies)
                .followRedirects(HttpClient.Redirect.NEVER).build();

        HttpResponse<String> get(String path) throws IOException, InterruptedException {
            String accept = path.startsWith("/api/") || path.startsWith("/actuator/") ? "application/json" : "text/html";
            return http.send(HttpRequest.newBuilder(uri(path)).header("Accept", accept).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }

        HttpResponse<String> send(String method, String path, String contentType, String body, String csrfToken)
                throws IOException, InterruptedException {
            return send(method, path, contentType, body, csrfToken, "application/json");
        }

        /** Accept 를 정해 보낸다 (CSV 다운로드는 화면 JS 와 같은 CSV_ACCEPT) */
        HttpResponse<String> send(String method, String path, String contentType, String body, String csrfToken, String accept)
                throws IOException, InterruptedException {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                    .header("Content-Type", contentType)
                    .header("Accept", accept)
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
            if (csrfToken != null) {
                builder.header("X-XSRF-TOKEN", csrfToken);
            }
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }

        String cookie(String name) {
            return cookies.getCookieStore().getCookies().stream()
                    .filter(c -> c.getName().equals(name)).map(HttpCookie::getValue).findFirst().orElse(null);
        }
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
