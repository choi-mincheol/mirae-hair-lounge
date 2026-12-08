package com.hairlounge.mirae.domain.user;

import org.springframework.jdbc.core.JdbcTemplate;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import com.jayway.jsonpath.JsonPath;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 사용자 관리 통합 테스트 — 실제 로그인한 관리자가 등록·잠금 해제·비밀번호 초기화·역할 변경을 하고,
 * 그 결과가 대상의 로그인·세션에 반영되는지. (T02-02, docs/menus/M02-user.md 시나리오 2·4·5)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB), BCrypt 실제 인코더.
 * "마지막 관리자" 규칙은 같은 DB 를 쓰는 다른 테스트의 관리자 계정 수에 따라 결과가 달라지므로 단위 테스트(UserCommandServiceTest)에서 검증한다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class UserAdminIntegrationTest {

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
    private long adminId;
    private Cookie[] admin;

    @BeforeEach
    void loginAsAdmin() throws Exception {
        String loginId = createUser(UserRole.ADMIN);
        adminId = userMapper.findByLoginId(loginId).orElseThrow().userId();
        admin = cookies(login(loginId, PASSWORD).andExpect(status().isCreated()));
    }

    @AfterEach
    void cleanUp() {
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("등록 → 임시 비밀번호로 로그인하면 비밀번호 변경이 강제된다 / 같은 아이디 재등록 409 (시나리오 2)")
    void createThenLoginWithTemporaryPassword() throws Exception {
        String loginId = "ua" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);

        MvcResult created = mockMvc.perform(post("/api/v1/users").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"userName\":\"신규직원\",\"role\":\"USER\"}"))
                .andExpect(status().isCreated()).andReturn();
        String body = created.getResponse().getContentAsString();
        String temporaryPassword = JsonPath.read(body, "$.temporaryPassword");
        long newId = ((Number) JsonPath.read(body, "$.userId")).longValue();
        redisKeys.add("auth:user-sessions:" + newId);

        login(loginId, temporaryPassword).andExpect(status().isCreated()).andExpect(jsonPath("$.mustChangePassword").value(true));
        assertThat(userMapper.findById(newId).orElseThrow().createdBy()).isEqualTo(adminId);
        // 감사 로그 (T08-01): 등록 CREATE — 행위자는 관리자, 임시 비밀번호는 상세에 없다
        assertThat(audits(newId)).containsExactly("CREATE by " + adminId);
        assertThat(jdbc.queryForObject("SELECT detail::text FROM audit_log WHERE target_type = 'USER' AND target_id = ?",
                String.class, newId)).contains(loginId).doesNotContain(temporaryPassword);
        mockMvc.perform(post("/api/v1/users").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"userName\":\"중복\",\"role\":\"USER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOGIN_ID_DUPLICATED"));
    }

    @Test
    @DisplayName("잠금 해제: 5회 실패로 잠긴 계정을 ACTIVE 로 바꾸면 바로 로그인된다 (시나리오 4)")
    void unlockThenLogin() throws Exception {
        String loginId = createUser(UserRole.USER);
        long userId = userMapper.findByLoginId(loginId).orElseThrow().userId();
        for (int i = 0; i < 5; i++) {
            login(loginId, "Wrong#pw2026");
        }
        login(loginId, PASSWORD).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        mockMvc.perform(patch("/api/v1/users/" + userId).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.failedLoginCount").value(0));

        login(loginId, PASSWORD).andExpect(status().isCreated());
        assertThat(audits(userId)).containsExactly("UNLOCK by " + adminId);
    }

    @Test
    @DisplayName("비밀번호 초기화: 대상의 기존 세션 401, 이전 비밀번호 실패, 임시 비밀번호 로그인 + 변경 강제 (시나리오 5)")
    void resetPasswordEndsSessions() throws Exception {
        String loginId = createUser(UserRole.USER);
        long userId = userMapper.findByLoginId(loginId).orElseThrow().userId();
        Cookie[] target = cookies(login(loginId, PASSWORD).andExpect(status().isCreated()));

        MvcResult reset = mockMvc.perform(put("/api/v1/users/" + userId + "/password").with(csrf()).cookie(admin))
                .andExpect(status().isOk()).andReturn();
        String temporaryPassword = JsonPath.read(reset.getResponse().getContentAsString(), "$.temporaryPassword");

        mockMvc.perform(get("/api/v1/users/me").cookie(target)).andExpect(status().isUnauthorized());
        login(loginId, PASSWORD).andExpect(status().isUnauthorized());
        login(loginId, temporaryPassword).andExpect(status().isCreated()).andExpect(jsonPath("$.mustChangePassword").value(true));
        assertThat(audits(userId)).containsExactly("RESET_PASSWORD by " + adminId);
        assertThat(jdbc.queryForObject("SELECT detail::text FROM audit_log WHERE target_type = 'USER' AND target_id = ?",
                String.class, userId)).doesNotContain(temporaryPassword).doesNotContainIgnoringCase("bcrypt");
    }

    @Test
    @DisplayName("역할 변경: 대상의 기존 토큰은 401, 다시 로그인하면 새 역할로 관리자 API 사용 가능")
    void roleChangeRequiresRelogin() throws Exception {
        String loginId = createUser(UserRole.USER);
        long userId = userMapper.findByLoginId(loginId).orElseThrow().userId();
        Cookie[] target = cookies(login(loginId, PASSWORD).andExpect(status().isCreated()));
        mockMvc.perform(get("/api/v1/users").cookie(target)).andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/users/" + userId).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        mockMvc.perform(get("/api/v1/users").cookie(target)).andExpect(status().isUnauthorized());
        Cookie[] relogin = cookies(login(loginId, PASSWORD).andExpect(status().isCreated()));
        mockMvc.perform(get("/api/v1/users").cookie(relogin)).andExpect(status().isOk());
        assertThat(audits(userId)).containsExactly("CHANGE_ROLE by " + adminId);
        assertThat(jdbc.queryForObject("SELECT detail #>> '{changes,role,after}' FROM audit_log WHERE target_type = 'USER' AND target_id = ?",
                String.class, userId)).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("감사 로그 조회(T08-02): 역할 변경 → 감사 로그 API 에서 대상으로 찾으면 CHANGE_ROLE 한 줄, 행위자 아이디·이름, 상세는 객체(역할 전→후)")
    void roleChangeShowsInAuditLogApi() throws Exception {
        String loginId = createUser(UserRole.USER);
        long userId = userMapper.findByLoginId(loginId).orElseThrow().userId();
        mockMvc.perform(patch("/api/v1/users/" + userId).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());
        String adminLoginId = userMapper.findById(adminId).orElseThrow().loginId();

        mockMvc.perform(get("/api/v1/audit-logs").cookie(admin)
                        .param("targetType", "USER").param("targetId", String.valueOf(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("CHANGE_ROLE"))
                .andExpect(jsonPath("$.content[0].loginId").value(adminLoginId))
                .andExpect(jsonPath("$.content[0].userName").value("관리테스트"))
                .andExpect(jsonPath("$.content[0].detail.target.loginId").value(loginId))
                .andExpect(jsonPath("$.content[0].detail.changes.role.before").value("USER"))
                .andExpect(jsonPath("$.content[0].detail.changes.role.after").value("ADMIN"));
        // 같은 대상, 3개월을 넘는 기간 → 400
        mockMvc.perform(get("/api/v1/audit-logs").cookie(admin).param("from", "2026-01-01").param("to", "2026-12-31"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("to"));
    }

    /** 이 사용자를 대상으로 한 감사 로그 — "행위 by 행위자ID" (기록 순, 대상 ID 로 격리 — 감사 로그는 지울 수 없어 남는다) */
    private List<String> audits(long targetUserId) {
        return jdbc.queryForList("SELECT action || ' by ' || user_id FROM audit_log WHERE target_type = 'USER' AND target_id = ? "
                + "ORDER BY audit_id", String.class, targetUserId);
    }

    @Test
    @DisplayName("본인 계정: 역할 변경·비밀번호 초기화 409 SELF_CHANGE_NOT_ALLOWED")
    void selfChangeRejected() throws Exception {
        mockMvc.perform(patch("/api/v1/users/" + adminId).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_CHANGE_NOT_ALLOWED"));
        mockMvc.perform(put("/api/v1/users/" + adminId + "/password").with(csrf()).cookie(admin))
                .andExpect(status().isConflict());
    }

    // ===== 도구 =====

    private String createUser(UserRole role) {
        String loginId = "ua" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "관리테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId, String password) throws Exception {
        String ip = "ua-" + UUID.randomUUID();
        redisKeys.add("auth:login-rate:" + ip);
        ResultActions result = mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + password + "\"}"));
        Cookie at = result.andReturn().getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        if (at != null) {
            redisKeys.add("auth:session:" + jwtProvider.parse(at.getValue()).sessionId());
        }
        return result;
    }

    private static Cookie[] cookies(ResultActions login) {
        MvcResult r = login.andReturn();
        return new Cookie[]{r.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE),
                r.getResponse().getCookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE)};
    }
}
