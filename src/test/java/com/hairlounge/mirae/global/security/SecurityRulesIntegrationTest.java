package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.support.auth.TestSessions;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 보안 규칙 통합 테스트 — 실제 SecurityConfig + 세션 쿠키 인증(PostgreSQL 세션 저장소). (T01-04, ISMS A-10·W-3 — T11-01 세션 방식)
 *
 * <p>@WithMockUser 같은 가짜 인증이 아니라, 역할별 사용자를 DB 에 만들어 실제 로그인 API 로 받은 세션 쿠키로 요청한다.
 * 아직 컨트롤러가 없는 주소(사용자 관리 API 등)는 "권한 검사를 통과하면 404, 막히면 401/403"으로 규칙을 확인한다.</p>
 */
@SpringBootTest(properties = {"mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class SecurityRulesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;

    // ===== 로그인 없이 접근 가능한 주소 =====

    @Test
    @DisplayName("로그인 화면·정적 파일·상태 확인은 로그인 없이 열린다 (상태 확인은 상세 없이 UP/DOWN 만)")
    void publicResources() throws Exception {
        mockMvc.perform(get("/login")).andExpect(status().isOk());
        mockMvc.perform(get("/css/app.css")).andExpect(status().isOk());
        mockMvc.perform(get("/js/common/api.js")).andExpect(status().isOk());
        mockMvc.perform(get("/favicon.svg")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    // ===== 로그인 안 함 =====

    @Test
    @DisplayName("로그인 없이 API 호출 → 401 ProblemDetail(UNAUTHORIZED, code 가 최상위 필드)")
    void anonymousApiGets401ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/products").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType("application/problem+json;charset=UTF-8"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.instance").value("/api/v1/products"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    @DisplayName("로그인 없이 화면 → 로그인 화면으로 이동")
    void anonymousScreenRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("Spring 기본 로그인 폼·HTTP Basic·기본 계정은 없다 (Basic 인증 헤더 → 401, 폼 로그인 POST /login → 처리되지 않고 로그인 화면으로)")
    void noDefaultLoginMechanisms() throws Exception {
        mockMvc.perform(get("/api/v1/products").header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjp4"))
                .andExpect(status().isUnauthorized());
        MvcResult formLogin = mockMvc.perform(post("/login").with(csrf()).param("username", "user").param("password", "x"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andReturn();
        assertThat(formLogin.getResponse().getCookie(TestSessions.SESSION_COOKIE)).isNull();
    }

    // ===== 세션 상태 =====

    @Test
    @DisplayName("유효한 세션 → 화면이 열리고 상단 바에 세션의 사용자 이름이 보인다")
    void validSessionOpensScreen() throws Exception {
        Cookie session = sessionFor(UserRole.USER);

        mockMvc.perform(get("/dashboard").cookie(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("보안테스트")));
    }

    @Test
    @DisplayName("변조된 세션 쿠키(값 일부 변경 — 풀면 제어 문자가 섞임) → 500 이 아니라 401")
    void tamperedSessionCookieRejected() throws Exception {
        Cookie session = sessionFor(UserRole.USER);
        // 진짜 세션 ID 의 첫 글자를 NUL 로 바꿔 다시 Base64 — 그대로 DB 조회에 쓰이면 PostgreSQL 오류(500)가 나는 값
        String sessionId = new String(Base64.getDecoder().decode(session.getValue()), StandardCharsets.UTF_8);
        Cookie tampered = new Cookie(session.getName(),
                Base64.getEncoder().encodeToString(("\u0000" + sessionId.substring(1)).getBytes(StandardCharsets.UTF_8)));
        // 다른 세션 ID 로 바꾼 값(형식은 맞음)
        Cookie otherId = new Cookie(session.getName(),
                Base64.getEncoder().encodeToString(java.util.UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/v1/products").cookie(tampered)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/products").cookie(otherId)).andExpect(status().isUnauthorized());
    }

    // ===== 권한 (ISMS A-10) =====

    @Test
    @DisplayName("일반 사용자 → 사용자 관리 API 403 ProblemDetail(ACCESS_DENIED), 관리자 화면 403")
    void userCannotAccessAdmin() throws Exception {
        Cookie at = sessionFor(UserRole.USER);

        mockMvc.perform(get("/api/v1/users").cookie(at))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType("application/problem+json;charset=UTF-8"))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get("/admin/users").cookie(at)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("관리자 → 사용자 관리 API 권한 통과: 200 페이지 응답 (T02-01 에서 API 생성 — 이전에는 404)")
    void adminPassesAdminRule() throws Exception {
        mockMvc.perform(get("/api/v1/users").cookie(sessionFor(UserRole.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    @DisplayName("일반 사용자도 내 정보 API(/api/v1/users/me)는 권한 통과 (관리자 전용 규칙보다 우선)")
    void userCanAccessOwnInfo() throws Exception {
        // T01-06 에서 실제 API 가 생겨 DB 에 있는 계정으로 확인한다 (가짜 사용자 ID 면 서비스가 401 "계정 없음" 응답)
        String loginId = "me" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode("Mirae#2026Erp"), "내정보테스트",
                UserRole.USER, false, null, null);
        userMapper.insert(param);
        Cookie at = TestSessions.cookies(TestSessions.login(mockMvc, loginId, "Mirae#2026Erp"))[0];

        mockMvc.perform(get("/api/v1/users/me").cookie(at))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value(loginId));
    }

    // ===== 상품 메뉴 (M03) — 조회는 로그인 사용자, 변경은 ADMIN (T03-01, 2026-12-03 승인) =====

    @Test
    @DisplayName("상품 메뉴: 일반 사용자도 조회는 통과(카테고리·상품 200), 변경 요청은 URL 규칙 단계에서 403")
    void productMenuWritesRequireAdmin() throws Exception {
        Cookie user = sessionFor(UserRole.USER);

        mockMvc.perform(get("/api/v1/product-categories").cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mockMvc.perform(get("/api/v1/products").cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        // 빈 본문 '{}' 은 입력 검증에 걸린다 → 403 이면 URL 규칙이 막은 것. @PreAuthorize 만 있었다면 400 이 나온다 (S-042)
        Object[][] writes = {
                {HttpMethod.POST, "/api/v1/product-categories"}, {HttpMethod.PUT, "/api/v1/product-categories/1"},
                {HttpMethod.DELETE, "/api/v1/product-categories/1"},
                {HttpMethod.POST, "/api/v1/products"}, {HttpMethod.PUT, "/api/v1/products/1"},
                {HttpMethod.PATCH, "/api/v1/products/1"}, {HttpMethod.DELETE, "/api/v1/products/1"},
                {HttpMethod.POST, "/api/v1/products/1/skus"}, {HttpMethod.PATCH, "/api/v1/products/1/skus/2"},
        };
        for (Object[] w : writes) {
            mockMvc.perform(request((HttpMethod) w[0], (String) w[1]).with(csrf()).cookie(user)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    @DisplayName("상품 메뉴: 관리자 변경 요청은 URL 규칙 통과 — 빈 본문이라 입력 검증 400 (등록·옵션 판매상태)")
    void adminPassesProductMenuRule() throws Exception {
        Cookie admin = sessionFor(UserRole.ADMIN);

        mockMvc.perform(post("/api/v1/products").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(request(HttpMethod.PATCH, "/api/v1/products/1/skus/2").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"));
    }

    // ===== 거래처 메뉴 (M04) — 조회·등록·수정은 로그인 사용자, 상태 변경·삭제는 ADMIN (T04-02, 2026-12-03 승인) =====

    @Test
    @DisplayName("거래처 메뉴: 일반 사용자 비활성(PATCH)·삭제(DELETE)는 본문과 상관없이 URL 규칙 단계에서 403, 등록·수정은 규칙 통과(빈 본문이라 400)")
    void customerStatusAndDeleteRequireAdmin() throws Exception {
        Cookie user = sessionFor(UserRole.USER);

        // 빈 본문 '{}' 은 입력 검증에 걸린다 → 403 이면 URL 규칙이 막은 것. @PreAuthorize 만 있었다면 PATCH 는 400 이 나온다 (S-042)
        mockMvc.perform(request(HttpMethod.PATCH, "/api/v1/customers/1").with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(request(HttpMethod.DELETE, "/api/v1/customers/1").with(csrf()).cookie(user))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/customers").with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("salonName"));
        mockMvc.perform(request(HttpMethod.PUT, "/api/v1/customers/1").with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("salonName"));
    }

    @Test
    @DisplayName("거래처 메뉴: 관리자 비활성 요청은 URL 규칙 통과 — 빈 본문이라 입력 검증 400")
    void adminPassesCustomerMenuRule() throws Exception {
        mockMvc.perform(request(HttpMethod.PATCH, "/api/v1/customers/1").with(csrf()).cookie(sessionFor(UserRole.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"));
    }

    @Test
    @DisplayName("수금 API(T09-01): 일반 사용자 삭제(DELETE)는 ID 형식이 틀려도 URL 규칙 단계에서 403 (S-042), 등록·조회는 규칙 통과 / 관리자 삭제는 규칙 통과(없는 수금 404)")
    void receiptDeleteRequiresAdmin() throws Exception {
        Cookie user = sessionFor(UserRole.USER);
        mockMvc.perform(request(HttpMethod.DELETE, "/api/v1/receipts/1").with(csrf()).cookie(user))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(request(HttpMethod.DELETE, "/api/v1/receipts/abc").with(csrf()).cookie(user))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/receipts").with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/v1/receivables").param("asOf", "bad-date").cookie(user)).andExpect(status().isBadRequest());

        mockMvc.perform(request(HttpMethod.DELETE, "/api/v1/receipts/" + Long.MAX_VALUE).with(csrf()).cookie(sessionFor(UserRole.ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));
    }

    @Test
    @DisplayName("감사 로그 API(T08-02): 일반 사용자는 날짜 형식이 틀려도 URL 규칙 단계에서 403 (@PreAuthorize 만이면 400 — S-042), 관리자는 같은 요청이 400·정상 요청 200")
    void auditLogApiRequiresAdmin() throws Exception {
        Cookie user = sessionFor(UserRole.USER);
        mockMvc.perform(get("/api/v1/audit-logs").cookie(user)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs").param("from", "bad-date").cookie(user))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get("/admin/audit-logs").cookie(user)).andExpect(status().isForbidden());

        Cookie admin = sessionFor(UserRole.ADMIN);
        mockMvc.perform(get("/api/v1/audit-logs").param("from", "bad-date").cookie(admin)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/audit-logs").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    @DisplayName("접속기록 API(T08-02b): 일반 사용자는 목록·반복 실패 모두 입력이 틀려도 URL 규칙 단계에서 403 (S-042), 관리자는 같은 요청이 400·정상 요청 200")
    void loginHistoryApiRequiresAdmin() throws Exception {
        Cookie user = sessionFor(UserRole.USER);
        mockMvc.perform(get("/api/v1/login-histories").cookie(user)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/login-histories").param("eventType", "HACK").cookie(user))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get("/api/v1/login-histories/repeated-failures").param("from", "bad-date").cookie(user))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/login-histories").cookie(user)).andExpect(status().isForbidden());

        Cookie admin = sessionFor(UserRole.ADMIN);
        mockMvc.perform(get("/api/v1/login-histories").param("eventType", "HACK").cookie(admin)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/login-histories").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
        mockMvc.perform(get("/api/v1/login-histories/repeated-failures").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    // ===== CSRF (ISMS W-3) =====

    @Test
    @DisplayName("로그인한 사용자라도 CSRF 토큰 없이 변경 요청하면 403 ProblemDetail")
    void csrfRequiredForChanges() throws Exception {
        mockMvc.perform(post("/api/v1/products").cookie(sessionFor(UserRole.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    // 화면 meta·CSRF 쿠키(XSRF-TOKEN)·서버 세션 없음은 CsrfRealServerIntegrationTest 에서 실제 서버로 확인한다
    // (MockMvc 의 csrf() 도우미가 CSRF 저장소를 테스트용으로 바꿔 끼워 실제 동작을 볼 수 없기 때문)

    // ===== 실제 로그인 → 쿠키로 화면 이용 =====

    @Test
    @DisplayName("로그인 API 로 받은 쿠키로 대시보드가 열린다 (로그인 → 인증 전체 흐름)")
    void loginThenUseCookie() throws Exception {
        String loginId = "sec" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode("Mirae#2026Erp"), "흐름테스트",
                UserRole.USER, false, null, null);
        userMapper.insert(param);

        Cookie[] at = TestSessions.cookies(TestSessions.login(mockMvc, loginId, "Mirae#2026Erp").andExpect(status().isCreated()));

        mockMvc.perform(get("/dashboard").cookie(at))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("흐름테스트")));
    }

    /** 이 역할의 사용자(이름 "보안테스트")를 DB 에 만들고 실제 로그인 API 로 받은 세션 쿠키를 돌려준다 */
    private Cookie sessionFor(UserRole role) throws Exception {
        String loginId = "sr" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userMapper.insert(new UserInsertParam(loginId, passwordEncoder.encode("Mirae#2026Erp"), "보안테스트", role, false, null, null));
        return TestSessions.cookies(TestSessions.login(mockMvc, loginId, "Mirae#2026Erp"))[0];
    }
}
