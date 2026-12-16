package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 로그인 세션 관리 — 세션 시작·종료, 사용자 세션 강제 종료, 현재 세션의 사용자 정보 갱신.
 * (T11-01 — JWT·Redis 세션을 대신한다. 설계: docs/02-architecture.md 4장, docs/menus/M01-auth.md F-AUTH-01·03·04)
 *
 * <p>세션은 Spring Session JDBC 가 PostgreSQL({@code spring_session})에 저장한다. 브라우저에는 세션 ID 쿠키
 * {@code MIRAE_SID}(HttpOnly·SameSite=Strict·세션 쿠키 — {@code AuthConfig#sessionCookieSerializer})만 간다.
 * 매 요청 인증은 Spring Security 가 세션의 보안 컨텍스트를 읽어 한다 (별도 인증 필터 없음).</p>
 *
 * <table>
 *   <caption>보안 규칙 (docs/02-architecture.md 4장, .claude/project/01-invariants.md)</caption>
 *   <tr><th>규칙</th><th>구현</th></tr>
 *   <tr><td>세션은 로그인할 때만 만든다</td><td>{@link #start} — 로그인 전 화면은 세션 없음 (SecurityConfig: 세션 생성 정책 NEVER)</td></tr>
 *   <tr><td>세션 고정 공격 방지</td><td>{@link #start} — 요청에 이미 세션이 있으면 지우고 <b>새 세션 ID</b> 로 시작</td></tr>
 *   <tr><td>유휴 30분 만료</td><td>{@link #start} — 세션의 {@code maxInactiveInterval} = {@code mirae.auth.session-idle-timeout}</td></tr>
 *   <tr><td>절대 12시간 만료</td><td>{@code AbsoluteSessionTimeoutFilter} — 세션 생성 시각 기준</td></tr>
 *   <tr><td>사용자당 동시 세션 2개 (ISMS A-9)</td><td>{@link #start} — 새 세션을 만들기 전에 가장 오래된 세션부터 종료</td></tr>
 *   <tr><td>역할·상태 변경, 비밀번호 초기화·변경 → 세션 종료</td><td>{@link #endAllForUser}</td></tr>
 *   <tr><td>로그아웃 즉시 무효</td><td>{@link #logout} — 세션 삭제(DB). 블랙리스트 불필요</td></tr>
 * </table>
 *
 * <p>사용자별 세션 검색 이름({@code principal_name})은 <b>사용자 ID</b> 다 ({@link #principalName}) — 화면 표시 이름은 같은 이름이 있을 수 있어
 * 쓰지 않는다. 세션 ID 는 로그에 남기지 않는다 (ISMS L-4).</p>
 */
@Component
public class LoginSessionManager {

    private static final Logger log = LoggerFactory.getLogger(LoginSessionManager.class);

    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;
    private final AuthProperties properties;
    private final LoginHistoryRecorder historyRecorder;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public LoginSessionManager(FindByIndexNameSessionRepository<? extends Session> sessionRepository,
                               AuthProperties properties, LoginHistoryRecorder historyRecorder) {
        this.sessionRepository = sessionRepository;
        this.properties = properties;
        this.historyRecorder = historyRecorder;
    }

    /** 사용자별 세션 검색 이름 = 사용자 ID 문자열 ({@code spring_session.principal_name}) */
    public static String principalName(long userId) {
        return Long.toString(userId);
    }

    /**
     * 로그인 세션을 시작한다 — 로그인 성공 직후 한 번 ({@code AuthApiController}).
     *
     * <ol>
     *   <li>요청에 세션이 있으면(다른 계정으로 로그인해 있던 브라우저 등) 지운다 → 세션 고정 공격 방지</li>
     *   <li>같은 사용자의 다른 세션이 한도({@code max-sessions-per-user})에 찼으면 가장 오래된 것부터 종료</li>
     *   <li>새 세션 생성 — 유휴 만료 설정, 사용자 검색 이름(사용자 ID), 보안 컨텍스트(로그인 사용자) 저장</li>
     * </ol>
     * 세션 쿠키({@code MIRAE_SID})는 Spring Session 이 응답에 붙인다.
     */
    public void start(LoginUser user, HttpServletRequest request, HttpServletResponse response) {
        HttpSession previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        int evicted = evictOldest(user.userId());
        if (evicted > 0) {
            log.info("동시 로그인 한도 초과로 이전 세션 {}개 종료: userId={}", evicted, user.userId());
        }

        HttpSession session = request.getSession(true);
        session.setMaxInactiveInterval(Math.toIntExact(properties.sessionIdleTimeout().toSeconds()));
        session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, principalName(user.userId()));
        saveUser(user, request, response);
    }

    /**
     * 현재 세션의 로그인 사용자 정보를 바꾼다 — 본인 비밀번호 변경 후 "비밀번호 변경 필요" 표시를 내릴 때.
     * 세션 ID·생성 시각(절대 만료 기준)은 그대로다.
     */
    public void updateCurrentUser(LoginUser user, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) == null) {
            return;
        }
        saveUser(user, request, response);
    }

    /**
     * 로그아웃 — 접속기록(LOGOUT)을 남기고 세션을 지운다 (API {@code DELETE /api/v1/auth/sessions/current}).
     * 화면의 {@code POST /logout} 은 Spring Security 가 세션을 지우고, 접속기록만 {@link #recordLogout} 으로 남긴다.
     */
    public void logout(LoginUser user, HttpServletRequest request) {
        recordLogout(user, ClientInfo.from(request));
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        contextHolder.clearContext();
    }

    /** 로그아웃 접속기록 + 애플리케이션 로그 */
    public void recordLogout(LoginUser user, ClientInfo client) {
        historyRecorder.logout(user.userId(), client);
        log.info("로그아웃: userId={}", user.userId());
    }

    /**
     * 사용자의 로그인 세션을 모두 종료한다 — 역할·상태 변경, 비밀번호 초기화(관리자), 본인 비밀번호 변경(현재 세션 제외).
     *
     * @param keepSessionId 남길 세션 ID (본인 비밀번호 변경 시 지금 쓰는 세션). 없으면 null — 전부 종료
     * @return 종료한 세션 수
     */
    public int endAllForUser(long userId, String keepSessionId) {
        int count = 0;
        for (String sessionId : sessionRepository.findByPrincipalName(principalName(userId)).keySet()) {
            if (!sessionId.equals(keepSessionId)) {
                sessionRepository.deleteById(sessionId);
                count++;
            }
        }
        return count;
    }

    /** 요청의 현재 세션 ID (세션이 없으면 null) — 본인 비밀번호 변경 시 이 세션만 남기기 위해 */
    public static String currentSessionId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : session.getId();
    }

    /** 새 세션이 들어갈 자리를 만든다 — 남은 세션이 한도-1 개가 되도록 가장 오래된(생성 시각이 이른) 것부터 지운다 */
    private int evictOldest(long userId) {
        List<? extends Session> sessions = sessionRepository.findByPrincipalName(principalName(userId)).values().stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Session::getCreationTime))
                .toList();
        int over = sessions.size() - (properties.maxSessionsPerUser() - 1);
        for (int i = 0; i < over; i++) {
            sessionRepository.deleteById(sessions.get(i).getId());
        }
        return Math.max(over, 0);
    }

    /** 보안 컨텍스트(로그인 사용자)를 현재 요청과 세션에 저장한다 */
    private void saveUser(LoginUser user, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
        contextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }
}
