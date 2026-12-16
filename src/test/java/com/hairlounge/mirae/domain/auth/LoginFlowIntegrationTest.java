package com.hairlounge.mirae.domain.auth;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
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
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인 전체 흐름 통합 테스트 — 실제 앱 + embedded PostgreSQL. (T01-03, docs/menus/M01-auth.md 4장 시나리오 1~5)
 *
 * <p>단위 테스트로는 확인할 수 없는 것을 검증한다.</p>
 * <ul>
 *   <li>로그인 실패 시 예외가 나도 <b>실패 횟수·잠금이 DB 에 커밋되는지</b> (트랜잭션 noRollbackFor)</li>
 *   <li>세션 쿠키({@code MIRAE_SID})와 DB 세션(spring_session)이 실제로 연결되는지 — 쿠키 속성, 사용자 색인, 비밀번호 미저장 (T11-01)</li>
 * </ul>
 *
 * <p>이 테스트는 롤백되지 않으므로 아이디·IP 를 테스트마다 고유하게 만든다 (세션은 빌드마다 새 embedded DB 라 남아도 된다).
 * 요청 제한 지연은 0초로 둔다.</p>
 */
@SpringBootTest(properties = {"mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class LoginFlowIntegrationTest {

    private static final String URL = "/api/v1/auth/sessions";
    private static final String PASSWORD = "Mirae#2026Erp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("시나리오 1: 올바른 계정 → 201, 세션 쿠키 MIRAE_SID(HttpOnly·SameSite=Strict·Path=/·브라우저 닫으면 삭제), DB 세션(사용자 색인·유휴 30분), 비밀번호·해시 미저장, 최근 로그인 시각")
    void successfulLogin() throws Exception {
        long userId = createUser(UserRole.ADMIN);

        MvcResult result = login(loginIdOf(userId), PASSWORD, newIp())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn();

        // 세션 쿠키 하나만 — 다른 인증 쿠키(옛 MIRAE_AT/MIRAE_RT)·JSESSIONID 없음
        List<String> setCookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String sessionCookie = setCookies.stream().filter(c -> c.startsWith(TestSessions.SESSION_COOKIE + "=")).findFirst().orElseThrow();
        assertThat(sessionCookie).contains("HttpOnly").contains("SameSite=Strict").contains("Path=/")
                .doesNotContain("Max-Age").doesNotContain("Expires").doesNotContain("Secure");
        assertThat(setCookies).noneMatch(c -> c.startsWith("MIRAE_AT") || c.startsWith("MIRAE_RT") || c.startsWith("JSESSIONID"));

        // 쿠키 값(Base64) = DB 세션 ID, 사용자 색인 = 사용자 ID, 유휴 만료 30분
        String sessionId = TestSessions.sessionId(new Cookie[]{result.getResponse().getCookie(TestSessions.SESSION_COOKIE)});
        Map<String, Object> session = jdbc.queryForMap(
                "SELECT primary_id, principal_name, max_inactive_interval FROM spring_session WHERE session_id = ?", sessionId);
        assertThat(session).containsEntry("principal_name", String.valueOf(userId)).containsEntry("max_inactive_interval", 1800);
        // 세션 속성(직렬화된 보안 컨텍스트)에 비밀번호·해시가 없다 (ISMS L-4)
        String hash = userMapper.findById(userId).orElseThrow().passwordHash();
        List<byte[]> attributes = jdbc.queryForList("SELECT attribute_bytes FROM spring_session_attributes WHERE session_primary_id = ?",
                byte[].class, session.get("primary_id"));
        assertThat(attributes).isNotEmpty().allSatisfy(bytes -> assertThat(new String(bytes, StandardCharsets.ISO_8859_1))
                .doesNotContain(PASSWORD).doesNotContain(hash));

        AppUser user = userMapper.findById(userId).orElseThrow();
        assertThat(user.lastLoginAt()).isNotNull();
        assertThat(user.failedLoginCount()).isZero();
    }

    @Test
    @DisplayName("시나리오 4: 5회 연속 실패 → 1~4회 LOGIN_FAILED, 5회째 ACCOUNT_LOCKED, DB 에 잠금이 커밋되고 이후 올바른 비밀번호도 거부")
    void fiveFailuresLockAccount() throws Exception {
        long userId = createUser(UserRole.USER);
        String loginId = loginIdOf(userId);
        String ip = newIp();

        for (int i = 1; i <= 4; i++) {
            login(loginId, "Wrong#pass" + i, ip).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        }
        // 예외 응답이었지만 실패 횟수가 롤백되지 않고 DB 에 남아 있어야 한다
        assertThat(userMapper.findById(userId).orElseThrow().failedLoginCount()).isEqualTo(4);

        login(loginId, "Wrong#pass5", ip).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        AppUser locked = userMapper.findById(userId).orElseThrow();
        assertThat(locked.status()).isEqualTo(UserStatus.LOCKED);
        assertThat(locked.failedLoginCount()).isEqualTo(5);
        assertThat(locked.lockedUntil()).isNotNull();

        login(loginId, PASSWORD, ip).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    @DisplayName("시나리오 2·3: 비밀번호 틀림과 없는 아이디는 같은 코드·제목·문구로 응답한다 (계정 존재 여부 비노출)")
    void wrongPasswordAndUnknownIdLookTheSame() throws Exception {
        long userId = createUser(UserRole.USER);
        String ip = newIp();

        String wrongPassword = login(loginIdOf(userId), "Wrong#pass1", ip).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownId = login("nosuch" + UUID.randomUUID().toString().substring(0, 8), "Wrong#pass1", ip)
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();

        // timestamp 를 뺀 나머지(코드·제목·문구·상태)가 같아야 한다
        assertThat(withoutTimestamp(wrongPassword)).isEqualTo(withoutTimestamp(unknownId));
    }

    @Test
    @DisplayName("비활성 계정은 올바른 비밀번호여도 LOGIN_FAILED")
    void disabledUserCannotLogin() throws Exception {
        long userId = createUser(UserRole.USER);
        jdbc.update("UPDATE app_user SET status = 'DISABLED' WHERE user_id = ?", userId);

        login(loginIdOf(userId), PASSWORD, newIp()).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
    }

    @Test
    @DisplayName("같은 IP 에서 1분에 20회를 넘으면 올바른 계정도 LOGIN_FAILED, 다른 IP 에서는 로그인된다")
    void rateLimitPerIp() throws Exception {
        long userId = createUser(UserRole.USER);
        String ip = newIp();
        for (int i = 0; i < 20; i++) {
            // 계정 잠금과 섞이지 않게 없는 아이디로 20회 채운다
            login("nosuch" + i, "x", ip).andExpect(status().isUnauthorized());
        }

        login(loginIdOf(userId), PASSWORD, ip).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));

        login(loginIdOf(userId), PASSWORD, newIp()).andExpect(status().isCreated());
    }

    // ===== 도구 =====

    private ResultActions login(String loginId, String password, String ip) throws Exception {
        String body = "{\"loginId\":\"" + loginId + "\",\"password\":\"" + password + "\"}";
        return mockMvc.perform(post(URL).with(csrf()).with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** 고유 아이디의 사용자를 만든다 (비밀번호는 PASSWORD 의 BCrypt 해시) */
    private long createUser(UserRole role) {
        String loginId = "it" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "통합테스트", role, true, null, null);
        userMapper.insert(param);
        return param.getUserId();
    }

    private String loginIdOf(long userId) {
        return userMapper.findById(userId).orElseThrow().loginId();
    }

    /** 테스트마다 고유한 가짜 IP — 요청 제한 카운터가 다른 테스트와 섞이지 않게 */
    private String newIp() {
        return "it-" + UUID.randomUUID();
    }

    private static String withoutTimestamp(String json) {
        return json.replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }
}
