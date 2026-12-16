package com.hairlounge.mirae.domain.user;

import java.util.Map;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static com.hairlounge.mirae.support.auth.TestSessions.cookies;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 비밀번호 변경 통합 테스트 — 첫 로그인 변경 강제 → 변경 → 다른 세션 종료 → 새 비밀번호 로그인. (T01-06, docs/menus/M01-auth.md 시나리오)
 *
 * <p>실제 앱 + embedded PostgreSQL(세션 저장 포함), BCrypt 실제 인코더. 변경한 세션은 그대로 쓰고(세션의 로그인 사용자만 갱신 — T11-01),
 * 같은 사용자의 다른 세션은 끝난다.</p>
 */
@SpringBootTest(properties = {"mirae.auth.rate-limit-delay=0s"})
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
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("변경 강제: 첫 로그인 계정은 화면 → 비밀번호 변경 화면으로 이동, 다른 API → 403 PASSWORD_CHANGE_REQUIRED, 변경 화면·내 정보는 허용")
    void firstLoginIsForcedToChange() throws Exception {
        User user = createUser(true);
        Cookie[] login = cookies(login(user.loginId(), INITIAL).andExpect(jsonPath("$.mustChangePassword").value(true)));

        mockMvc.perform(get("/dashboard").cookie(login))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/my/password"));
        mockMvc.perform(get("/api/v1/products").cookie(login))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        mockMvc.perform(get("/my/password").cookie(login)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/me").cookie(login))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value(user.loginId()))
                .andExpect(jsonPath("$.mustChangePassword").value(true));
    }

    @Test
    @DisplayName("변경 성공: 같은 세션으로 바로 대시보드·다른 API 이용(변경 강제 해제), 다른 세션 종료, 이전 비밀번호 로그인 실패·새 비밀번호 로그인 성공, 이력 1건")
    void changeEndsOtherSessionsAndSwitchesPassword() throws Exception {
        User user = createUser(true);
        Cookie[] mine = cookies(login(user.loginId(), INITIAL));
        Cookie[] other = cookies(login(user.loginId(), INITIAL));

        mockMvc.perform(changeRequest(mine, INITIAL, CHANGED)).andExpect(status().isNoContent());

        // 변경한 세션은 그대로 — 세션에 저장된 로그인 사용자의 "변경 필요" 표시가 풀려 바로 쓸 수 있다
        mockMvc.perform(get("/dashboard").cookie(mine)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/products").cookie(mine)).andExpect(status().isOk());
        // 다른 PC·브라우저의 세션은 종료 (DB 에서도 지워짐)
        mockMvc.perform(get("/api/v1/users/me").cookie(other)).andExpect(status().isUnauthorized());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spring_session WHERE principal_name = ?", Integer.class,
                String.valueOf(user.userId()))).isEqualTo(1);
        // 비밀번호 교체 확인
        login(user.loginId(), INITIAL).andExpect(status().isUnauthorized());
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
    @DisplayName("재사용 금지: 직전 비밀번호로 되돌리면 400 PASSWORD_REUSED, 현재 비밀번호 틀림은 400 CURRENT_PASSWORD_MISMATCH")
    void reuseAndWrongCurrentRejected() throws Exception {
        User user = createUser(false);
        Cookie[] mine = cookies(login(user.loginId(), INITIAL));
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

    private User createUser(boolean mustChange) {
        String loginId = "pc" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(INITIAL), "변경테스트", UserRole.USER,
                mustChange, null, null);
        userMapper.insert(param);
        return new User(param.getUserId(), loginId);
    }

    private ResultActions login(String loginId, String password) throws Exception {
        return TestSessions.login(mockMvc, loginId, password);
    }

    private org.springframework.test.web.servlet.RequestBuilder changeRequest(Cookie[] session, String current, String next) {
        return put("/api/v1/users/me/password").with(csrf()).cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next
                        + "\",\"newPasswordConfirm\":\"" + next + "\"}");
    }
}
