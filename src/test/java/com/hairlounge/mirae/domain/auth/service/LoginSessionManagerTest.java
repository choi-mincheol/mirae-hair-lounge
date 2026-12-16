package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.MapSession;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link LoginSessionManager} 단위 테스트. (T11-01 — 세션 고정 방지, 동시 로그인 2개, 세션 강제 종료, 로그아웃)
 *
 * <p>세션 저장소는 Mock, HTTP 세션은 {@link MockHttpSession}. 실제 DB 세션과 함께 동작하는지는
 * {@code SessionLifecycleIntegrationTest}·{@code UserAdminIntegrationTest}·{@code PasswordChangeIntegrationTest} 에서 확인한다.</p>
 */
class LoginSessionManagerTest {

    private static final LoginUser USER = new LoginUser(7L, "김직원", UserRole.USER, true);

    @SuppressWarnings("unchecked")
    private final FindByIndexNameSessionRepository<MapSession> repository = mock(FindByIndexNameSessionRepository.class);
    private final LoginHistoryRecorder recorder = mock(LoginHistoryRecorder.class);
    private final LoginSessionManager manager = new LoginSessionManager(repository,
            new AuthProperties(5, Duration.ofMinutes(30), 20, Duration.ZERO, Duration.ofMinutes(30), false, Duration.ofHours(12), 2),
            recorder);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("로그인: 새 세션에 유휴 30분·사용자 색인(사용자 ID)·보안 컨텍스트(LoginUser) 저장 — 비밀번호·해시 없음")
    void startStoresUserInNewSession() {
        given(repository.findByPrincipalName("7")).willReturn(Map.of());
        MockHttpServletRequest request = new MockHttpServletRequest();

        manager.start(USER, request, new MockHttpServletResponse());

        MockHttpSession session = (MockHttpSession) request.getSession(false);
        assertThat(session).isNotNull();
        assertThat(session.getMaxInactiveInterval()).isEqualTo(1800);
        assertThat(session.getAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME)).isEqualTo("7");
        SecurityContext context = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context.getAuthentication().getPrincipal()).isEqualTo(USER);
        assertThat(context.getAuthentication().getCredentials()).isNull();
        assertThat(context.getAuthentication().getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER");
        verify(repository, never()).deleteById(anyString());
    }

    @Test
    @DisplayName("세션 고정 방지: 로그인 전부터 있던 세션은 지우고 새 세션(다른 ID)을 만든다")
    void startReplacesPreviousSession() {
        given(repository.findByPrincipalName("7")).willReturn(Map.of());
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession previous = new MockHttpSession(null, "before-login");
        request.setSession(previous);

        manager.start(USER, request, new MockHttpServletResponse());

        assertThat(previous.isInvalid()).isTrue();
        assertThat(request.getSession(false).getId()).isNotEqualTo("before-login");
    }

    @Test
    @DisplayName("동시 로그인 2개: 이미 2개면 가장 오래된 세션 1개를 지운다 (새 세션까지 2개) / 1개면 지우지 않는다")
    void startEvictsOldestBeyondLimit() {
        Map<String, MapSession> two = new LinkedHashMap<>();
        two.put("newer", session("newer", Instant.parse("2026-12-16T02:00:00Z")));
        two.put("older", session("older", Instant.parse("2026-12-16T01:00:00Z")));
        given(repository.findByPrincipalName("7")).willReturn(two);

        manager.start(USER, new MockHttpServletRequest(), new MockHttpServletResponse());

        verify(repository).deleteById("older");
        verify(repository, never()).deleteById("newer");
    }

    @Test
    @DisplayName("동시 로그인: 세션이 1개뿐이면 아무것도 지우지 않는다")
    void startKeepsSingleExistingSession() {
        given(repository.findByPrincipalName("7")).willReturn(Map.of("only", session("only", Instant.parse("2026-12-16T01:00:00Z"))));

        manager.start(USER, new MockHttpServletRequest(), new MockHttpServletResponse());

        verify(repository, never()).deleteById(anyString());
    }

    @Test
    @DisplayName("사용자 세션 전부 종료: 남길 세션(현재)만 빼고 지우고 지운 개수를 돌려준다 / 남길 세션이 없으면(null) 전부")
    void endAllForUser() {
        Map<String, MapSession> sessions = new LinkedHashMap<>();
        sessions.put("s1", session("s1", Instant.parse("2026-12-16T01:00:00Z")));
        sessions.put("s2", session("s2", Instant.parse("2026-12-16T02:00:00Z")));
        given(repository.findByPrincipalName("7")).willReturn(sessions);

        assertThat(manager.endAllForUser(7L, "s2")).isEqualTo(1);
        verify(repository).deleteById("s1");
        verify(repository, never()).deleteById("s2");

        assertThat(manager.endAllForUser(7L, null)).isEqualTo(2);
        verify(repository).deleteById("s2");
    }

    @Test
    @DisplayName("로그아웃: 접속기록 LOGOUT(IP·브라우저) → 세션 삭제 → 보안 컨텍스트 비움")
    void logout() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.7");
        request.addHeader("User-Agent", "Chrome/1");
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);

        manager.logout(USER, request);

        verify(recorder).logout(7L, new ClientInfo("10.0.0.7", "Chrome/1"));
        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("현재 사용자 갱신(비밀번호 변경 후): 세션이 있으면 보안 컨텍스트를 새 LoginUser 로 바꾸고, 세션이 없으면 만들지 않는다")
    void updateCurrentUser() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        LoginUser changed = USER.passwordChanged();

        manager.updateCurrentUser(changed, request, new MockHttpServletResponse());

        SecurityContext context = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context.getAuthentication().getPrincipal()).isEqualTo(new LoginUser(7L, "김직원", UserRole.USER, false));

        MockHttpServletRequest noSession = new MockHttpServletRequest();
        manager.updateCurrentUser(changed, noSession, new MockHttpServletResponse());
        assertThat(noSession.getSession(false)).isNull();
        verifyNoInteractions(repository);
    }

    private static MapSession session(String id, Instant createdAt) {
        MapSession session = new MapSession(id);
        session.setCreationTime(createdAt);
        return session;
    }
}
