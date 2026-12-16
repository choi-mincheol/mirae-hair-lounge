package com.hairlounge.mirae.support.auth;

import com.hairlounge.mirae.global.config.AuthConfig;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 통합 테스트(실제 앱 + MockMvc)용 로그인 도구. (T11-01 — 세션 로그인)
 *
 * <p>실제 로그인 API({@code POST /api/v1/auth/sessions})를 호출해 서버 세션을 만들고, 응답의 세션 쿠키
 * {@value #SESSION_COOKIE} 를 다음 요청에 붙여 쓰게 한다. 가짜 인증({@code @WithMockUser})이 아니라
 * 실제 로그인·세션 저장(PostgreSQL)·세션 조회를 그대로 거친다.</p>
 *
 * <p>로그인 요청 제한(IP 당 1분 20회)은 앱 메모리에 있어 같은 앱을 쓰는 다른 테스트와 횟수가 섞이므로,
 * 요청마다 <b>고유 IP</b>(remoteAddr)를 쓴다. 세션은 DB 에 남아도 만료되면 정리되고, 빌드마다 새 embedded DB 라 지울 필요가 없다.</p>
 */
public final class TestSessions {

    /** 세션 쿠키 이름 */
    public static final String SESSION_COOKIE = AuthConfig.SESSION_COOKIE;

    private TestSessions() {
    }

    /** 고유 IP 로 로그인 요청을 보낸다 (성공·실패 판정은 호출한 쪽에서) */
    public static ResultActions login(MockMvc mockMvc, String loginId, String password) throws Exception {
        String ip = "t-" + UUID.randomUUID();
        return mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + password + "\"}"));
    }

    /**
     * 로그인 응답의 세션 쿠키 — {@code .cookie(...)} 에 그대로 넘긴다.
     *
     * @throws IllegalStateException 로그인이 실패해 세션 쿠키가 없을 때 (테스트가 엉뚱한 곳에서 실패하지 않게)
     */
    public static Cookie[] cookies(ResultActions login) {
        Cookie session = login.andReturn().getResponse().getCookie(SESSION_COOKIE);
        if (session == null) {
            throw new IllegalStateException("로그인 응답에 세션 쿠키(" + SESSION_COOKIE + ")가 없습니다 — 로그인 실패?");
        }
        return new Cookie[]{session};
    }

    /** 세션 쿠키 값 → DB 세션 ID ({@code spring_session.session_id}) — 쿠키 값은 세션 ID 의 Base64 */
    public static String sessionId(Cookie[] cookies) {
        for (Cookie cookie : cookies) {
            if (SESSION_COOKIE.equals(cookie.getName())) {
                return new String(Base64.getDecoder().decode(cookie.getValue()), StandardCharsets.UTF_8);
            }
        }
        throw new IllegalArgumentException("세션 쿠키(" + SESSION_COOKIE + ")가 없습니다");
    }
}
