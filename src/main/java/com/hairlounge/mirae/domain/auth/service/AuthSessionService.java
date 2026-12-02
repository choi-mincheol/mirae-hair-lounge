package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.security.jwt.AccessTokenClaims;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.global.security.jwt.TokenValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * 로그인 세션 수명 관리 — 매 요청 인증, 토큰 재발급(회전·재사용 탐지), 로그아웃. (T01-05 — F-AUTH-03·04, ISMS A-8·A-9·W-4)
 *
 * <p><b>매 요청 인증 ({@link #authenticate})</b> — 인증 필터가 호출</p>
 * <ol>
 *   <li>Access Token 이 유효하면: 블랙리스트(로그아웃된 토큰) 확인 → 세션 확인 → 절대 12시간 확인 → <b>세션 30분 연장</b> → 인증</li>
 *   <li>Access Token 이 만료됐거나 없으면: Refresh Token 으로 <b>재발급</b> (아래)</li>
 *   <li>Access Token 이 위조·형식 오류면: 인증하지 않음 (재발급도 하지 않음 — 시크릿 교체 시 모든 로그인을 끊기 위함)</li>
 * </ol>
 *
 * <p><b>재발급 (회전)</b>: Refresh Token 은 한 번 쓰면 버리고 새로 받는다. 이미 버린 토큰이 다시 오면 탈취로 보고
 * <b>그 사용자의 모든 세션을 종료</b>한다. 단, 회전 직후 10초 안에 이전 토큰이 오면 여러 탭·동시 요청으로 보고
 * 새 Access Token 만 준다. (docs/09-redis-guide.md 4.3)</p>
 *
 * <p><b>로그아웃 ({@link #logout})</b>: 세션 삭제(→ Refresh Token 무효) + Access Token 블랙리스트(남은 시간만큼) → 즉시 무효.</p>
 *
 * <p>접속기록: 로그아웃({@code LOGOUT})·재사용 탐지({@code TOKEN_REUSE})를 남긴다 (T01-08). 토큰 원문은 로그에 남기지 않는다.</p>
 */
@Service
public class AuthSessionService {

    private static final Logger log = LoggerFactory.getLogger(AuthSessionService.class);

    private final JwtProvider jwtProvider;
    private final SessionStore sessionStore;
    private final AuthProperties properties;
    private final Clock clock;
    private final LoginHistoryRecorder historyRecorder;

    public AuthSessionService(JwtProvider jwtProvider, SessionStore sessionStore, AuthProperties properties, Clock clock,
                              LoginHistoryRecorder historyRecorder) {
        this.jwtProvider = jwtProvider;
        this.sessionStore = sessionStore;
        this.properties = properties;
        this.clock = clock;
        this.historyRecorder = historyRecorder;
    }

    /**
     * 요청의 쿠키로 인증한다.
     *
     * @param accessToken  {@code MIRAE_AT} 쿠키 값 (없으면 null)
     * @param refreshToken {@code MIRAE_RT} 쿠키 값 (없으면 null)
     * @param client       요청한 클라이언트 (토큰 재사용 탐지 시 접속기록용, T01-08)
     */
    public AuthOutcome authenticate(String accessToken, String refreshToken, ClientInfo client) {
        Instant now = clock.instant();
        if (accessToken != null) {
            try {
                return authenticateAccessToken(jwtProvider.parse(accessToken), now);
            } catch (TokenValidationException e) {
                if (e.getReason() == TokenValidationException.Reason.INVALID) {
                    log.debug("위조·형식 오류 Access Token — 인증하지 않음");
                    return AuthOutcome.anonymous();
                }
                // 만료 → 아래에서 Refresh Token 으로 재발급 시도
            }
        }
        if (refreshToken != null) {
            return refresh(refreshToken, now, client);
        }
        return AuthOutcome.anonymous();
    }

    private AuthOutcome authenticateAccessToken(AccessTokenClaims claims, Instant now) {
        if (sessionStore.isBlacklisted(claims.tokenId())) {
            return AuthOutcome.anonymous();
        }
        Optional<StoredSession> session = sessionStore.find(claims.sessionId());
        if (session.isEmpty()) {
            return AuthOutcome.anonymous();
        }
        if (isAbsoluteExpired(session.get(), now)) {
            sessionStore.delete(claims.sessionId(), claims.userId());
            log.info("로그인 후 {} 경과로 세션 종료: userId={}", properties.sessionAbsoluteTimeout(), claims.userId());
            return AuthOutcome.clear();
        }
        sessionStore.touch(claims.sessionId());
        return AuthOutcome.authenticated(LoginUser.from(claims));
    }

    /** Refresh Token 으로 재발급한다 */
    private AuthOutcome refresh(String refreshToken, Instant now, ClientInfo client) {
        String sessionId = SecureTokens.sessionIdOf(refreshToken);
        if (sessionId == null) {
            return AuthOutcome.clear();
        }
        Optional<StoredSession> found = sessionStore.find(sessionId);
        if (found.isEmpty()) {
            return AuthOutcome.clear();
        }
        StoredSession session = found.get();
        if (isAbsoluteExpired(session, now)) {
            sessionStore.delete(sessionId, session.userId());
            return AuthOutcome.clear();
        }

        String newRefreshToken = SecureTokens.newRefreshToken(sessionId);
        RotationResult result = sessionStore.rotate(sessionId, SecureTokens.sha256(refreshToken),
                SecureTokens.sha256(newRefreshToken), now, properties.refreshGracePeriod());
        return switch (result) {
            case ROTATED -> {
                // 새 Refresh Token 으로 교체됨 (Lua 스크립트가 세션 유휴 시간도 연장) → 새 Access Token 과 함께 내려준다
                String accessToken = newAccessToken(session);
                yield AuthOutcome.refreshed(LoginUser.from(jwtProvider.parse(accessToken)), accessToken, newRefreshToken);
            }
            case GRACE -> {
                // 다른 탭이 방금 회전함 → Refresh Token 은 그대로 두고(브라우저는 이미 새 것을 받음) Access Token 만 새로
                sessionStore.touch(sessionId);
                String accessToken = newAccessToken(session);
                yield AuthOutcome.refreshed(LoginUser.from(jwtProvider.parse(accessToken)), accessToken, null);
            }
            case REUSED -> {
                int terminated = sessionStore.deleteAllForUser(session.userId(), null);
                log.warn("이미 사용된 Refresh Token 재사용 탐지 — 탈취 의심으로 사용자 세션 {}개 모두 종료: userId={}",
                        terminated, session.userId());
                historyRecorder.tokenReuse(session.userId(), client);
                yield AuthOutcome.clear();
            }
            case INVALID, NOT_FOUND -> AuthOutcome.clear();
        };
    }

    /**
     * 로그아웃한다 — 세션 삭제(Refresh Token 무효) + Access Token 블랙리스트(남은 유효시간 동안).
     */
    public void logout(LoginUser loginUser, ClientInfo client) {
        sessionStore.delete(loginUser.sessionId(), loginUser.userId());
        sessionStore.blacklist(loginUser.tokenId(), Duration.between(clock.instant(), loginUser.expiresAt()));
        historyRecorder.logout(loginUser.userId(), client);
        log.info("로그아웃: userId={}", loginUser.userId());
    }

    private boolean isAbsoluteExpired(StoredSession session, Instant now) {
        return !now.isBefore(session.loginAt().plus(properties.sessionAbsoluteTimeout()));
    }

    /** 세션 정보(DB 조회 없이)로 새 Access Token 을 만든다 */
    private String newAccessToken(StoredSession session) {
        return jwtProvider.createAccessToken(session.userId(), session.role(), session.sessionId(), session.userName(),
                session.mustChangePassword());
    }
}
