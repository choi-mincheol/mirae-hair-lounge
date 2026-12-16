package com.hairlounge.mirae.domain.auth;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static com.hairlounge.mirae.support.auth.TestSessions.cookies;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인 세션 수명 통합 테스트 — 실제 앱 + embedded PostgreSQL 세션 저장소(spring_session). (T11-01, ISMS A-8·A-9, docs/menus/M01-auth.md)
 *
 * <p>세션 방식에서 지켜야 하는 규칙을 실제 요청으로 확인한다.</p>
 * <ul>
 *   <li>로그인하면 세션 ID 가 새로 발급된다 (세션 고정 공격 방지 — 로그인 전 세션을 이어 쓰지 않음)</li>
 *   <li>로그아웃하면 세션이 DB 에서 지워져 같은 쿠키는 바로 401</li>
 *   <li>같은 사용자 동시 로그인 2개 — 3번째 로그인 때 가장 오래된 세션 종료</li>
 *   <li>유휴 30분 만료(요청마다 연장), 로그인 후 12시간 절대 만료</li>
 *   <li>위조·없는 세션 쿠키는 로그인하지 않은 것과 같다 (세션 ID 형식이 아니면 DB 조회도 하지 않음)</li>
 * </ul>
 *
 * <p>시간이 지난 상황은 DB 의 세션 시각(밀리초)을 직접 앞당겨 만든다 (실제로 기다리지 않음).</p>
 */
@SpringBootTest(properties = {"mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class SessionLifecycleIntegrationTest {

    private static final String PASSWORD = "Mirae#2026Erp";
    private static final String ME = "/api/v1/users/me";
    private static final long MINUTE = 60_000L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("세션 고정 방지: 이미 세션이 있는 브라우저로 다시 로그인하면 새 세션 ID 가 발급되고 이전 세션은 DB 에서 지워진다")
    void loginIssuesNewSessionId() throws Exception {
        String loginId = createUser();
        Cookie[] first = cookies(TestSessions.login(mockMvc, loginId, PASSWORD));

        MvcResult again = mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).cookie(first)
                        .with(r -> {
                            r.setRemoteAddr("sl-" + UUID.randomUUID());
                            return r;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        Cookie[] second = {again.getResponse().getCookie(TestSessions.SESSION_COOKIE)};

        assertThat(TestSessions.sessionId(second)).isNotEqualTo(TestSessions.sessionId(first));
        assertThat(sessionExists(first)).isFalse();
        mockMvc.perform(get(ME).cookie(first)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ME).cookie(second)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그아웃(DELETE): 204 + 세션 쿠키 만료(Max-Age=0), DB 세션 삭제, 같은 쿠키로 다시 요청하면 401")
    void logoutDeletesSession() throws Exception {
        Cookie[] session = cookies(TestSessions.login(mockMvc, createUser(), PASSWORD));
        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());

        MvcResult logout = mockMvc.perform(delete("/api/v1/auth/sessions/current").with(csrf()).cookie(session))
                .andExpect(status().isNoContent()).andReturn();

        assertThat(logout.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(c -> assertThat(c).startsWith(TestSessions.SESSION_COOKIE + "=").contains("Max-Age=0"));
        assertThat(sessionExists(session)).isFalse();
        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("동시 로그인 2개 제한: 3번째 로그인 때 가장 오래된 세션만 끝나고 나머지 2개는 계속 쓸 수 있다 (ISMS A-9)")
    void thirdLoginEvictsOldest() throws Exception {
        String loginId = createUser();
        Cookie[] first = cookies(TestSessions.login(mockMvc, loginId, PASSWORD));
        Cookie[] second = cookies(TestSessions.login(mockMvc, loginId, PASSWORD));
        mockMvc.perform(get(ME).cookie(first)).andExpect(status().isOk());

        Cookie[] third = cookies(TestSessions.login(mockMvc, loginId, PASSWORD));

        mockMvc.perform(get(ME).cookie(first)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ME).cookie(second)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(third)).andExpect(status().isOk());
        long userId = userMapper.findByLoginId(loginId).orElseThrow().userId();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM spring_session WHERE principal_name = ?", Integer.class,
                String.valueOf(userId))).isEqualTo(2);
    }

    @Test
    @DisplayName("유휴 만료: 마지막 요청 후 30분이 지나면 401 / 그 전에 요청하면 만료 시각이 다시 30분 뒤로 연장된다 (ISMS A-8)")
    void idleTimeout() throws Exception {
        Cookie[] active = cookies(TestSessions.login(mockMvc, createUser(), PASSWORD));
        // 29분 전에 마지막으로 쓴 것처럼 → 아직 유효, 요청하면 만료 시각이 지금+30분으로 연장
        shiftLastAccess(active, 29 * MINUTE);
        long before = expiryTime(active);
        mockMvc.perform(get(ME).cookie(active)).andExpect(status().isOk());
        assertThat(expiryTime(active)).isGreaterThan(before + 28 * MINUTE);

        Cookie[] idle = cookies(TestSessions.login(mockMvc, createUser(), PASSWORD));
        shiftLastAccess(idle, 31 * MINUTE);
        mockMvc.perform(get(ME).cookie(idle)).andExpect(status().isUnauthorized());
        // 화면 요청은 로그인 화면으로 이동
        mockMvc.perform(get("/dashboard").cookie(idle))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("절대 만료: 로그인 후 12시간이 지나면 계속 쓰던 세션이어도 401 + DB 세션 삭제 / 11시간 59분이면 유효")
    void absoluteTimeout() throws Exception {
        Cookie[] young = cookies(TestSessions.login(mockMvc, createUser(), PASSWORD));
        shiftCreation(young, 12 * 60 * MINUTE - MINUTE);
        mockMvc.perform(get(ME).cookie(young)).andExpect(status().isOk());

        Cookie[] old = cookies(TestSessions.login(mockMvc, createUser(), PASSWORD));
        shiftCreation(old, 12 * 60 * MINUTE + 1000);
        mockMvc.perform(get(ME).cookie(old)).andExpect(status().isUnauthorized());
        assertThat(sessionExists(old)).isFalse();
    }

    @Test
    @DisplayName("위조 세션 쿠키(아무 UUID)·형식이 틀린 값 → 로그인하지 않은 것과 같다 (API 401, DB 에 세션이 생기지 않음)")
    void forgedSessionCookieIsAnonymous() throws Exception {
        String fakeId = UUID.randomUUID().toString();
        Cookie forged = new Cookie(TestSessions.SESSION_COOKIE,
                Base64.getEncoder().encodeToString(fakeId.getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get(ME).cookie(forged)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ME).cookie(new Cookie(TestSessions.SESSION_COOKIE, "!!not-base64!!")))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM spring_session WHERE session_id = ?", Integer.class, fakeId)).isZero();
    }

    // 로그인 화면·실패한 로그인에 세션이 없는지는 CsrfRealServerIntegrationTest 에서 실제 서버로 본다
    // (MockMvc 의 csrf() 도우미가 CSRF 저장소를 세션 저장소로 바꿔 끼워, MockMvc 에서는 로그인 화면도 세션을 만든다 — S-021)

    // ===== 도구 =====

    private String createUser() {
        String loginId = "sl" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userMapper.insert(new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "세션테스트", UserRole.USER,
                false, null, null));
        return loginId;
    }

    private boolean sessionExists(Cookie[] session) {
        return jdbc.queryForObject("SELECT count(*) FROM spring_session WHERE session_id = ?", Integer.class,
                TestSessions.sessionId(session)) > 0;
    }

    private long expiryTime(Cookie[] session) {
        return jdbc.queryForObject("SELECT expiry_time FROM spring_session WHERE session_id = ?", Long.class,
                TestSessions.sessionId(session));
    }

    /** 마지막 사용 시각을 과거로 (만료 시각도 같은 만큼) — 그만큼 쓰지 않은 세션처럼 */
    private void shiftLastAccess(Cookie[] session, long millis) {
        jdbc.update("UPDATE spring_session SET last_access_time = last_access_time - ?, expiry_time = expiry_time - ? "
                + "WHERE session_id = ?", millis, millis, TestSessions.sessionId(session));
    }

    /** 생성 시각(= 로그인 시각)만 과거로 — 계속 쓰던 오래된 세션처럼 (유휴 만료와 무관) */
    private void shiftCreation(Cookie[] session, long millis) {
        jdbc.update("UPDATE spring_session SET creation_time = creation_time - ? WHERE session_id = ?",
                millis, TestSessions.sessionId(session));
    }
}
