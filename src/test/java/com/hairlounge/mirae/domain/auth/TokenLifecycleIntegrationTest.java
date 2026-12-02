package com.hairlounge.mirae.domain.auth;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.SecureTokens;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 토큰 수명 통합 테스트 — 실제 로그인 → 재발급(회전) → 재사용 탐지 → 로그아웃 → 동시 세션 제한. (T01-05, docs/menus/M01-auth.md 시나리오 6~9)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 만료된 Access Token 은 같은 시크릿·과거 시계로 만든 JwtProvider 로
 * 만들어 "15분 뒤" 상황을 기다리지 않고 재현한다. 유예 시간은 0초로 두어 재사용 탐지를 바로 확인한다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s",
        "mirae.auth.refresh-grace-period=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class TokenLifecycleIntegrationTest {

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
    private JwtProperties jwtProperties;
    @Autowired
    private StringRedisTemplate redis;

    private final List<String> redisKeys = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("시나리오 6: 만료된 Access Token + 유효 Refresh Token 으로 화면 요청 → 새 쿠키 2개가 발급되고 정상 응답")
    void expiredAccessTokenIsRefreshedTransparently() throws Exception {
        Login login = login(createUser());
        Cookie expiredAt = new Cookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE, expiredAccessToken(login));

        MvcResult result = mockMvc.perform(get("/dashboard").cookie(expiredAt, login.rt()))
                .andExpect(status().isOk()).andReturn();

        Cookie newAt = result.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        Cookie newRt = result.getResponse().getCookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE);
        assertThat(newAt).isNotNull();
        assertThat(newRt).isNotNull();
        assertThat(newRt.getValue()).isNotEqualTo(login.rt().getValue()).startsWith(login.sessionId() + ".");
        assertThat(jwtProvider.parse(newAt.getValue()).sessionId()).isEqualTo(login.sessionId());
        // Redis 에는 새 Refresh Token 의 해시가 저장된다
        assertThat(redis.opsForHash().get("auth:session:" + login.sessionId(), "rtHash"))
                .isEqualTo(SecureTokens.sha256(newRt.getValue()));
    }

    @Test
    @DisplayName("시나리오 7: 회전된(폐기된) Refresh Token 을 다시 쓰면 401 + 그 사용자의 모든 세션 삭제 + 쿠키 삭제")
    void reusedRefreshTokenKillsAllSessions() throws Exception {
        long userId = createUser();
        Login first = login(userId);
        Login second = login(userId);
        Cookie expiredAt = new Cookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE, expiredAccessToken(first));

        // 정상 회전 1회 → first.rt 는 이제 폐기된 토큰
        mockMvc.perform(get("/api/v1/auth/sessions/current").cookie(expiredAt, first.rt())); // 결과와 무관하게 필터에서 회전
        // 폐기된 토큰 재사용 (유예 0초)
        MvcResult reused = mockMvc.perform(put("/api/v1/auth/sessions/current").with(csrf()).cookie(expiredAt, first.rt()))
                .andExpect(status().isUnauthorized()).andReturn();

        assertThat(reused.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(c -> assertThat(c).contains("Max-Age=0"));
        assertThat(redis.hasKey("auth:session:" + first.sessionId())).isFalse();
        assertThat(redis.hasKey("auth:session:" + second.sessionId())).as("같은 사용자의 다른 세션도 종료").isFalse();
    }

    @Test
    @DisplayName("시나리오 8: 로그아웃(DELETE) 후 기존 Access Token 으로 API 호출 → 401 (블랙리스트), Refresh Token 도 무효")
    void logoutInvalidatesTokensImmediately() throws Exception {
        Login login = login(createUser());

        MvcResult logout = mockMvc.perform(delete("/api/v1/auth/sessions/current").with(csrf()).cookie(login.at()))
                .andExpect(status().isNoContent()).andReturn();
        String jti = jwtProvider.parse(login.at().getValue()).tokenId();
        redisKeys.add("auth:blacklist:" + jti);

        assertThat(logout.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(c -> assertThat(c).contains("Max-Age=0"));
        assertThat(redis.hasKey("auth:blacklist:" + jti)).isTrue();
        mockMvc.perform(get("/api/v1/products").cookie(login.at())).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/dashboard").cookie(login.rt())).andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("화면 로그아웃(POST /logout 폼)도 세션 삭제 + 블랙리스트 후 로그인 화면으로 이동")
    void formLogoutAlsoInvalidates() throws Exception {
        Login login = login(createUser());
        String jti = jwtProvider.parse(login.at().getValue()).tokenId();
        redisKeys.add("auth:blacklist:" + jti);

        mockMvc.perform(post("/logout").with(csrf()).cookie(login.at(), login.rt()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        assertThat(redis.hasKey("auth:session:" + login.sessionId())).isFalse();
        assertThat(redis.hasKey("auth:blacklist:" + jti)).isTrue();
    }

    @Test
    @DisplayName("동시 로그인 2개 제한: 3번째 로그인 시 가장 오래된 세션은 더 이상 인증되지 않는다 (ISMS A-9)")
    void thirdLoginEndsOldestSession() throws Exception {
        long userId = createUser();
        Login first = login(userId);
        Login second = login(userId);
        Login third = login(userId);

        mockMvc.perform(get("/api/v1/products").cookie(first.at())).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/dashboard").cookie(second.at())).andExpect(status().isOk());
        mockMvc.perform(get("/dashboard").cookie(third.at())).andExpect(status().isOk());
    }

    @Test
    @DisplayName("요청마다 세션 유휴 시간이 다시 30분으로 연장된다 (슬라이딩, ISMS A-8)")
    void requestExtendsIdleTimeout() throws Exception {
        Login login = login(createUser());
        String key = "auth:session:" + login.sessionId();
        redis.expire(key, java.time.Duration.ofSeconds(60));

        mockMvc.perform(get("/dashboard").cookie(login.at())).andExpect(status().isOk());

        assertThat(redis.getExpire(key, java.util.concurrent.TimeUnit.SECONDS)).isBetween(1790L, 1800L);
    }

    // ===== 도구 =====

    private record Login(Cookie at, Cookie rt, String sessionId) {
    }

    private long createUser() {
        String loginId = "tl" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "수명테스트", UserRole.USER,
                false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return param.getUserId();
    }

    private Login login(long userId) throws Exception {
        String loginId = userMapper.findById(userId).orElseThrow().loginId();
        String ip = "tl-" + UUID.randomUUID();
        redisKeys.add("auth:login-rate:" + ip);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).with(r -> {
                            r.setRemoteAddr(ip);
                            return r;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        Cookie at = result.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        Cookie rt = result.getResponse().getCookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE);
        String sessionId = jwtProvider.parse(at.getValue()).sessionId();
        redisKeys.add("auth:session:" + sessionId);
        return new Login(at, rt, sessionId);
    }

    /** 같은 시크릿으로, 20분 전 시계로 만든 (이미 만료된) Access Token */
    private String expiredAccessToken(Login login) {
        var claims = jwtProvider.parse(login.at().getValue());
        JwtProvider past = new JwtProvider(jwtProperties, Clock.fixed(Instant.now().minusSeconds(1200), ZoneOffset.UTC));
        return past.createAccessToken(claims.userId(), claims.role(), claims.sessionId(), claims.userName());
    }
}
