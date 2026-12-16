package com.hairlounge.mirae.global.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;

/**
 * 로그인 세션 절대 만료 필터 — 로그인(세션 생성) 후 일정 시간(12시간)이 지나면 활동 중이어도 세션을 끝낸다.
 * (T11-01 — 이전 JWT 구조의 절대 12시간 규칙을 그대로 옮김, ISMS A-8, 설정 {@code mirae.auth.session-absolute-timeout})
 *
 * <p>유휴 만료(30분)는 Spring Session 이 세션의 {@code maxInactiveInterval} 로 처리하지만, 계속 쓰는 세션은 끝없이 연장되므로
 * 이 필터가 세션 생성 시각을 따로 본다. 세션은 로그인할 때만 만들어지므로({@code LoginSessionManager#start}) 생성 시각 = 로그인 시각이다.</p>
 *
 * <p>만료면 세션을 지우고(Spring Session 이 쿠키도 만료시킴) 보안 컨텍스트를 비운 뒤 요청을 계속 보낸다 →
 * 보호된 주소면 이후 401(API) / 로그인 화면 이동(화면). 빈으로 등록하지 않는다 (서블릿 필터로 두 번 실행되는 일 방지 — SecurityConfig 에서 생성).</p>
 */
public class AbsoluteSessionTimeoutFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AbsoluteSessionTimeoutFilter.class);

    private final Duration absoluteTimeout;
    private final Clock clock;

    public AbsoluteSessionTimeoutFilter(Duration absoluteTimeout, Clock clock) {
        this.absoluteTimeout = absoluteTimeout;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && isExpired(session)) {
            session.invalidate();
            SecurityContextHolder.getContextHolderStrategy().clearContext();
            log.info("로그인 후 {} 경과로 세션 종료", absoluteTimeout);
        }
        chain.doFilter(request, response);
    }

    /** 세션 생성 시각 + 절대 만료 시간이 지났는지 (경계 시각 포함) */
    private boolean isExpired(HttpSession session) {
        try {
            return clock.millis() >= session.getCreationTime() + absoluteTimeout.toMillis();
        } catch (IllegalStateException alreadyInvalidated) {
            return false;
        }
    }
}
