package com.hairlounge.mirae.domain.user;

import java.util.Map;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.security.jwt.JwtProperties;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 비밀번호 변경 통합 테스트 — 첫 로그인 변경 강제 → 변경 → 다른 세션 종료 → 새 비밀번호 로그인. (T01-06, docs/menus/M01-auth.md 시나리오)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB), BCrypt 실제 인코더.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class PasswordChangeIntegrationTest {

    private static final String INITIAL = "Init#pass2026";
    private static final String CHANGED = "Changed#pw2026";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> redisKeys = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("변경 강제: 첫 로그인 계정은 화면 → 비밀번호 변경 화면으로 이동, 다른 API → 403 PASSWORD_CHANGE_REQUIRED, 변경 화면·내 정보는 허용")
    void firstLoginIsForcedToChange() throws Exception {
        User user = createUser(true);
        Login login = login(user.loginId(), INITIAL).andExpect(jsonPath("$.mustChangePassword").value(true)).login();

        mockMvc.perform(get("/dashboard").cookie(login.at()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/my/password"));
        mockMvc.perform(get("/api/v1/products").cookie(login.at()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        mockMvc.perform(get("/my/password").cookie(login.at())).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/me").cookie(login.at()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value(user.loginId()))
                .andExpect(jsonPath("$.mustChangePassword").value(true));
    }

    @Test
    @DisplayName("변경 성공: 새 토큰으로 바로 대시보드 이용, 다른 세션 종료, 이전 비밀번호 로그인 실패·새 비밀번호 로그인 성공, 이력 1건")
    void changeEndsOtherSessionsAndSwitchesPassword() throws Exception {
        User user = createUser(true);
        Login mine = login(user.loginId(), INITIAL).login();
        Login other = login(user.loginId(), INITIAL).login();

        MvcResult result = mockMvc.perform(changeRequest(mine, INITIAL, CHANGED))
                .andExpect(status().isNoContent()).andReturn();

        Cookie freshAt = result.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        assertThat(freshAt).isNotNull();
        assertThat(jwtProvider.parse(freshAt.getValue()).mustChangePassword()).isFalse();
        mockMvc.perform(get("/dashboard").cookie(freshAt, mine.rt())).andExpect(status().isOk());
        // 다른 PC·브라우저의 세션은 종료
        assertThat(redis.hasKey("auth:session:" + other.sessionId())).isFalse();
        mockMvc.perform(get("/api/v1/users/me").cookie(other.at())).andExpect(status().isUnauthorized());
        // 비밀번호 교체 확인
        login(user.loginId(), INITIAL).result().andExpect(status().isUnauthorized());
        login(user.loginId(), CHANGED).andExpect(jsonPath("$.mustChangePassword").value(false));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM password_history WHERE user_id = ?", Integer.class,
                user.userId())).isEqualTo(1);
        // 감사 로그 (T08-01): 본인 변경 CHANGE_PASSWORD 한 줄 — 행위자 = 대상 = 본인, 비밀번호는 상세에 없다
        Map<String, Object> audit = jdbcTemplate.queryForMap("SELECT action, user_id, login_id, detail::text AS detail FROM audit_log "
                + "WHERE target_type = 'USER' AND target_id = ?", user.userId());
        assertThat(audit).containsEntry("action", "CHANGE_PASSWORD").containsEntry("user_id", user.userId())
                .containsEntry("login_id", user.loginId());
        assertThat((String) audit.get("detail")).doesNotContain(INITIAL).doesNotContain(CHANGED);
    }

    @Test
    @DisplayName("변경 후 Access Token 이 만료돼 재발급돼도 변경 강제 표시가 되살아나지 않는다 (세션 표시도 해제)")
    void refreshAfterChangeStaysUnlocked() throws Exception {
        User user = createUser(true);
        Login mine = login(user.loginId(), INITIAL).login();
        mockMvc.perform(changeRequest(mine, INITIAL, CHANGED)).andExpect(status().isNoContent());

        JwtProvider past = new JwtProvider(jwtProperties, Clock.fixed(Instant.now().minusSeconds(1200), ZoneOffset.UTC));
        Cookie expiredAt = new Cookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE,
                past.createAccessToken(user.userId(), UserRole.USER, mine.sessionId(), "변경테스트", true));
        MvcResult refreshed = mockMvc.perform(get("/dashboard").cookie(expiredAt, mine.rt()))
                .andExpect(status().isOk()).andReturn();

        Cookie newAt = refreshed.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        assertThat(jwtProvider.parse(newAt.getValue()).mustChangePassword()).isFalse();
    }

    @Test
    @DisplayName("재사용 금지: 직전 비밀번호로 되돌리면 400 PASSWORD_REUSED, 현재 비밀번호 틀림은 400 CURRENT_PASSWORD_MISMATCH")
    void reuseAndWrongCurrentRejected() throws Exception {
        User user = createUser(false);
        Login mine = login(user.loginId(), INITIAL).login();
        mockMvc.perform(changeRequest(mine, INITIAL, CHANGED)).andExpect(status().isNoContent());

        mockMvc.perform(changeRequest(mine, CHANGED, INITIAL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_REUSED"));
        mockMvc.perform(changeRequest(mine, "Wrong#pw2026x", "Another#pw2026"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_MISMATCH"));
    }

    // ===== 도구 =====

    private record User(long userId, String loginId) {
    }

    private record Login(Cookie at, Cookie rt, String sessionId) {
    }

    /** 로그인 요청 결과 + (성공 시) 쿠키 */
    private record LoginCall(ResultActions result, PasswordChangeIntegrationTest test) {
        LoginCall andExpect(org.springframework.test.web.servlet.ResultMatcher matcher) throws Exception {
            result.andExpect(matcher);
            return this;
        }

        Login login() {
            MvcResult r = result.andReturn();
            Cookie at = r.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
            Cookie rt = r.getResponse().getCookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE);
            return new Login(at, rt, test.jwtProvider.parse(at.getValue()).sessionId());
        }
    }

    private User createUser(boolean mustChange) {
        String loginId = "pc" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(INITIAL), "변경테스트", UserRole.USER,
                mustChange, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return new User(param.getUserId(), loginId);
    }

    private LoginCall login(String loginId, String password) throws Exception {
        String ip = "pc-" + UUID.randomUUID();
        redisKeys.add("auth:login-rate:" + ip);
        ResultActions result = mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + password + "\"}"));
        // 로그인이 성공했으면 만들어진 세션 키를 항상 정리 대상에 넣는다 (검증만 하고 쿠키를 쓰지 않는 호출 포함)
        Cookie at = result.andReturn().getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        if (at != null) {
            redisKeys.add("auth:session:" + jwtProvider.parse(at.getValue()).sessionId());
        }
        return new LoginCall(result, this);
    }

    private org.springframework.test.web.servlet.RequestBuilder changeRequest(Login login, String current, String next) {
        return put("/api/v1/users/me/password").with(csrf()).cookie(login.at(), login.rt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next
                        + "\",\"newPasswordConfirm\":\"" + next + "\"}");
    }
}
