package com.hairlounge.mirae.domain.auth;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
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
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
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
 * 접속기록 통합 테스트 — 실제 로그인·로그아웃(API·화면)이 login_history 에 남는지. (T01-08 — F-AUTH-08, ISMS L-1)
 *
 * <p>실제 앱 + embedded PostgreSQL. 로그인 실패는 예외로 끝나 로그인 트랜잭션이 끝까지 가지 않지만
 * 기록은 별도 트랜잭션이라 남아야 한다.</p>
 *
 * <p>접속기록은 앱 계정이 지울 수 없으므로(위변조 방지) 고유한 아이디로 서로 구분한다.</p>
 */
@SpringBootTest(properties = {"mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class LoginHistoryIntegrationTest {

    private static final String PASSWORD = "Mirae#2026Erp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("실패 → 성공 → 로그아웃: LOGIN_FAIL(BAD_CREDENTIALS)·LOGIN_SUCCESS·LOGOUT 이 IP·브라우저 정보와 함께 순서대로 남는다")
    void failSuccessLogout() throws Exception {
        String loginId = createUser();
        long userId = userMapper.findByLoginId(loginId).orElseThrow().userId();

        login(loginId, "Wrong#pw2026").andExpect(status().isUnauthorized());
        Cookie[] session = cookies(login(loginId, PASSWORD).andExpect(status().isCreated()));
        mockMvc.perform(delete("/api/v1/auth/sessions/current").with(csrf()).cookie(session)
                        .header(HttpHeaders.USER_AGENT, "IT-Browser/1"))
                .andExpect(status().isNoContent());

        List<Map<String, Object>> rows = rows(loginId);
        assertThat(rows).extracting(r -> r.get("event_type"))
                .containsExactly("LOGIN_FAIL", "LOGIN_SUCCESS", "LOGOUT");
        assertThat(rows.get(0)).containsEntry("fail_reason", "BAD_CREDENTIALS").containsEntry("user_id", userId);
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.get("user_id")).isEqualTo(userId);
            assertThat(r.get("client_ip")).isNotNull();
            assertThat(r.get("user_agent")).isEqualTo("IT-Browser/1");
        });
    }

    @Test
    @DisplayName("없는 아이디: 사용자 ID 없이 LOGIN_FAIL(BAD_CREDENTIALS) 이 남는다")
    void unknownLoginId() throws Exception {
        String loginId = "nouser" + UUID.randomUUID().toString().substring(0, 8);

        login(loginId, PASSWORD).andExpect(status().isUnauthorized());

        assertThat(rows(loginId)).singleElement().satisfies(r -> {
            assertThat(r.get("user_id")).isNull();
            assertThat(r.get("event_type")).isEqualTo("LOGIN_FAIL");
            assertThat(r.get("fail_reason")).isEqualTo("BAD_CREDENTIALS");
        });
    }

    @Test
    @DisplayName("5회 연속 실패: 5번째에 LOGIN_FAIL + ACCOUNT_LOCKED(LOCKED), 이후 시도는 LOGIN_FAIL(LOCKED) — 실패 횟수도 정상 반영")
    void lockingIsRecorded() throws Exception {
        String loginId = createUser();

        for (int i = 0; i < 5; i++) {
            login(loginId, "Wrong#pw2026");
        }
        login(loginId, PASSWORD).andExpect(status().isUnauthorized());

        assertThat(rows(loginId)).extracting(r -> r.get("event_type") + "/" + r.get("fail_reason")).containsExactly(
                "LOGIN_FAIL/BAD_CREDENTIALS", "LOGIN_FAIL/BAD_CREDENTIALS", "LOGIN_FAIL/BAD_CREDENTIALS",
                "LOGIN_FAIL/BAD_CREDENTIALS", "LOGIN_FAIL/BAD_CREDENTIALS", "ACCOUNT_LOCKED/LOCKED", "LOGIN_FAIL/LOCKED");
        // 접속기록(별도 트랜잭션)이 로그인 트랜잭션의 실패 횟수·잠금 처리를 망가뜨리지 않았는지
        assertThat(userMapper.findByLoginId(loginId).orElseThrow().failedLoginCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("화면 로그아웃(POST /logout 폼): LOGOUT 이 남고 로그인 화면으로 이동, 그 세션은 바로 무효(401)")
    void formLogoutIsRecorded() throws Exception {
        String loginId = createUser();
        Cookie[] session = cookies(login(loginId, PASSWORD).andExpect(status().isCreated()));

        mockMvc.perform(post("/logout").with(csrf()).cookie(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
        mockMvc.perform(get("/api/v1/users/me").cookie(session)).andExpect(status().isUnauthorized());

        assertThat(rows(loginId)).extracting(r -> r.get("event_type")).containsExactly("LOGIN_SUCCESS", "LOGOUT");
    }

    // ===== 도구 =====

    private String createUser() {
        String loginId = "lh" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "기록테스트", UserRole.USER,
                false, null, null);
        userMapper.insert(param);
        return loginId;
    }

    private ResultActions login(String loginId, String password) throws Exception {
        String ip = "lh-" + UUID.randomUUID();
        return mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).with(r -> {
                    r.setRemoteAddr(ip); // 요청마다 다른 IP → 요청 한도(분당 20회)에 걸리지 않게
                    return r;
                })
                .header(HttpHeaders.USER_AGENT, "IT-Browser/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + password + "\"}"));
    }

    private List<Map<String, Object>> rows(String loginId) {
        return jdbcTemplate.queryForList(
                "SELECT * FROM login_history WHERE login_id = ? ORDER BY history_id", loginId);
    }
}
