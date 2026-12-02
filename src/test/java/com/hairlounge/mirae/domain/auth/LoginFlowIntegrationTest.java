package com.hairlounge.mirae.domain.auth;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.SecureTokens;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.security.jwt.AccessTokenClaims;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인 전체 흐름 통합 테스트 — 실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). (T01-03, docs/menus/M01-auth.md 4장 시나리오 1~5)
 *
 * <p>단위 테스트로는 확인할 수 없는 것을 검증한다.</p>
 * <ul>
 *   <li>로그인 실패 시 예외가 나도 <b>실패 횟수·잠금이 DB 에 커밋되는지</b> (트랜잭션 noRollbackFor)</li>
 *   <li>쿠키의 Access Token 과 Redis 세션이 실제로 연결되는지 (sid, RT 해시)</li>
 * </ul>
 *
 * <p>이 테스트는 롤백되지 않으므로 아이디·IP 를 테스트마다 고유하게 만들고, 만든 Redis 키는 끝나면 지운다.
 * 요청 제한 지연은 0초로 둔다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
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
    private JwtProvider jwtProvider;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private JdbcTemplate jdbc;

    private final List<String> redisKeys = new ArrayList<>();

    @AfterEach
    void cleanUpRedis() {
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("시나리오 1: 올바른 계정 → 201, HttpOnly 쿠키 2개, Redis 세션 생성(sid 일치·RT 해시), 최근 로그인 시각 기록")
    void successfulLogin() throws Exception {
        long userId = createUser(UserRole.ADMIN);
        String ip = newIp();

        MvcResult result = login(loginIdOf(userId), PASSWORD, ip)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn();

        Cookie at = result.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        Cookie rt = result.getResponse().getCookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE);
        assertThat(at).isNotNull();
        assertThat(rt).isNotNull();
        assertThat(at.isHttpOnly()).isTrue();
        assertThat(rt.isHttpOnly()).isTrue();

        AccessTokenClaims claims = jwtProvider.parse(at.getValue());
        assertThat(claims.userId()).isEqualTo(userId);
        String sessionKey = "auth:session:" + claims.sessionId();
        redisKeys.add(sessionKey);
        Map<Object, Object> session = redis.opsForHash().entries(sessionKey);
        assertThat(session).containsEntry("userId", String.valueOf(userId))
                .containsEntry("rtHash", SecureTokens.sha256(rt.getValue()))
                .containsEntry("ip", ip);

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

        MvcResult ok = login(loginIdOf(userId), PASSWORD, newIp()).andExpect(status().isCreated()).andReturn();
        redisKeys.add("auth:session:" + jwtProvider.parse(
                ok.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE).getValue()).sessionId());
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
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return param.getUserId();
    }

    private String loginIdOf(long userId) {
        return userMapper.findById(userId).orElseThrow().loginId();
    }

    /** 테스트마다 고유한 가짜 IP — 요청 제한 카운터가 다른 테스트와 섞이지 않게 */
    private String newIp() {
        String ip = "it-" + UUID.randomUUID();
        redisKeys.add("auth:login-rate:" + ip);
        return ip;
    }

    private static String withoutTimestamp(String json) {
        return json.replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }
}
