package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.security.jwt.AccessTokenClaims;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.global.security.jwt.TokenValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link AuthSessionService} 단위 테스트. (T01-05 — 매 요청 인증, 재발급·재사용 탐지, 절대 시간, 로그아웃)
 *
 * <p>Redis 원자 처리(Lua) 자체는 {@code RedisSessionStoreTest}, 전체 흐름은 {@code TokenLifecycleIntegrationTest} 에서 검증한다.</p>
 */
class AuthSessionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String SID = "sid-1";
    private static final String RT = SID + ".secret";

    private final JwtProvider jwtProvider = mock(JwtProvider.class);
    private final SessionStore sessionStore = mock(SessionStore.class);
    private final LoginHistoryRecorder recorder = mock(LoginHistoryRecorder.class);
    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.1", "Chrome");
    private final AuthSessionService service = new AuthSessionService(jwtProvider, sessionStore,
            new AuthProperties(5, Duration.ofMinutes(30), 20, Duration.ZERO, Duration.ofMinutes(30), false,
                    Duration.ofHours(12), 2, Duration.ofSeconds(10)),
            Clock.fixed(NOW, ZoneOffset.UTC), recorder);

    // ===== 유효한 Access Token =====

    @Test
    @DisplayName("유효한 Access Token + 세션 → 인증, 세션 유휴 시간 30분 연장 (재발급 없음)")
    void validAccessTokenAuthenticatesAndTouches() {
        given(jwtProvider.parse("at")).willReturn(claims("jti-1"));
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minusSeconds(3600))));

        AuthOutcome outcome = service.authenticate("at", RT, CLIENT);

        assertThat(outcome.user()).isNotNull();
        assertThat(outcome.user().userId()).isEqualTo(7L);
        assertThat(outcome.newAccessToken()).isNull();
        verify(sessionStore).touch(SID);
        verify(sessionStore, never()).rotate(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("로그아웃해서 블랙리스트에 오른 Access Token → 인증하지 않음 (Refresh Token 이 있어도 재발급 안 함)")
    void blacklistedAccessTokenRejected() {
        given(jwtProvider.parse("at")).willReturn(claims("jti-out"));
        given(sessionStore.isBlacklisted("jti-out")).willReturn(true);

        AuthOutcome outcome = service.authenticate("at", RT, CLIENT);

        assertThat(outcome.user()).isNull();
        verify(sessionStore, never()).rotate(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("세션이 없어진(유휴 30분 만료·강제 종료) 유효 토큰 → 인증하지 않음")
    void validTokenWithoutSessionRejected() {
        given(jwtProvider.parse("at")).willReturn(claims("jti-1"));
        given(sessionStore.find(SID)).willReturn(Optional.empty());

        assertThat(service.authenticate("at", null, CLIENT).user()).isNull();
    }

    @Test
    @DisplayName("로그인 후 12시간이 지난 세션 → 세션을 지우고 쿠키 삭제 (절대 시간, ISMS A-8)")
    void absoluteTimeoutEndsSession() {
        given(jwtProvider.parse("at")).willReturn(claims("jti-1"));
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minus(Duration.ofHours(12)))));

        AuthOutcome outcome = service.authenticate("at", RT, CLIENT);

        assertThat(outcome.user()).isNull();
        assertThat(outcome.clearCookies()).isTrue();
        verify(sessionStore).delete(SID, 7L);
    }

    @Test
    @DisplayName("위조된 Access Token → 인증하지 않고 재발급도 하지 않음 (시크릿 교체 시 모든 로그인 종료)")
    void invalidAccessTokenDoesNotRefresh() {
        given(jwtProvider.parse("forged")).willThrow(new TokenValidationException(TokenValidationException.Reason.INVALID, "x"));

        AuthOutcome outcome = service.authenticate("forged", RT, CLIENT);

        assertThat(outcome.user()).isNull();
        verify(sessionStore, never()).rotate(anyString(), anyString(), anyString(), any(), any());
    }

    // ===== 재발급 (회전) =====

    @Test
    @DisplayName("만료된 Access Token + 유효 Refresh Token → 회전 성공: 새 Access·Refresh Token 발급, 새 RT 도 {세션ID}.{난수} 형식")
    void expiredAccessTokenRotates() {
        givenExpiredAccessToken();
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minusSeconds(3600))));
        given(sessionStore.rotate(eq(SID), eq(SecureTokens.sha256(RT)), anyString(), eq(NOW), eq(Duration.ofSeconds(10))))
                .willReturn(RotationResult.ROTATED);
        givenNewAccessToken();

        AuthOutcome outcome = service.authenticate("expired", RT, CLIENT);

        assertThat(outcome.user()).isNotNull();
        assertThat(outcome.newAccessToken()).isEqualTo("new-at");
        assertThat(outcome.newRefreshToken()).startsWith(SID + ".").isNotEqualTo(RT);
        verify(jwtProvider).createAccessToken(7L, UserRole.USER, SID, "김직원", false);
    }

    @Test
    @DisplayName("Access Token 쿠키가 없어도 Refresh Token 만으로 재발급된다")
    void refreshWithoutAccessToken() {
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minusSeconds(60))));
        given(sessionStore.rotate(eq(SID), anyString(), anyString(), any(), any())).willReturn(RotationResult.ROTATED);
        givenNewAccessToken();

        assertThat(service.authenticate(null, RT, CLIENT).newRefreshToken()).isNotNull();
    }

    @Test
    @DisplayName("유예 시간 안의 이전 토큰(여러 탭) → Access Token 만 새로, Refresh Token 은 그대로")
    void graceIssuesOnlyAccessToken() {
        givenExpiredAccessToken();
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minusSeconds(60))));
        given(sessionStore.rotate(eq(SID), anyString(), anyString(), any(), any())).willReturn(RotationResult.GRACE);
        givenNewAccessToken();

        AuthOutcome outcome = service.authenticate("expired", RT, CLIENT);

        assertThat(outcome.user()).isNotNull();
        assertThat(outcome.newAccessToken()).isEqualTo("new-at");
        assertThat(outcome.newRefreshToken()).isNull();
        verify(sessionStore).touch(SID);
    }

    @Test
    @DisplayName("이미 쓴 Refresh Token 재사용(탈취 의심) → 그 사용자의 모든 세션 종료 + 쿠키 삭제")
    void reuseTerminatesAllSessions() {
        givenExpiredAccessToken();
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minusSeconds(60))));
        given(sessionStore.rotate(eq(SID), anyString(), anyString(), any(), any())).willReturn(RotationResult.REUSED);

        AuthOutcome outcome = service.authenticate("expired", RT, CLIENT);

        assertThat(outcome.user()).isNull();
        assertThat(outcome.clearCookies()).isTrue();
        verify(sessionStore).deleteAllForUser(7L, null);
        verify(recorder).tokenReuse(7L, CLIENT); // 접속기록 TOKEN_REUSE (T01-08)
    }

    @Test
    @DisplayName("일치하지 않는 Refresh Token → 쿠키 삭제, 세션 일괄 종료는 하지 않음")
    void invalidRefreshTokenClears() {
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minusSeconds(60))));
        given(sessionStore.rotate(eq(SID), anyString(), anyString(), any(), any())).willReturn(RotationResult.INVALID);

        AuthOutcome outcome = service.authenticate(null, RT, CLIENT);

        assertThat(outcome.clearCookies()).isTrue();
        verify(sessionStore, never()).deleteAllForUser(anyLong(), any());
    }

    @Test
    @DisplayName("형식이 틀린 Refresh Token(세션 ID 없음)·없는 세션 → 쿠키 삭제")
    void malformedOrUnknownRefreshTokenClears() {
        assertThat(service.authenticate(null, "no-dot-token", CLIENT).clearCookies()).isTrue();
        given(sessionStore.find("ghost")).willReturn(Optional.empty());
        assertThat(service.authenticate(null, "ghost.secret", CLIENT).clearCookies()).isTrue();
    }

    @Test
    @DisplayName("12시간 지난 세션은 Refresh Token 이 맞아도 재발급하지 않는다")
    void absoluteTimeoutBlocksRefresh() {
        given(sessionStore.find(SID)).willReturn(Optional.of(session(NOW.minus(Duration.ofHours(13)))));

        AuthOutcome outcome = service.authenticate(null, RT, CLIENT);

        assertThat(outcome.clearCookies()).isTrue();
        verify(sessionStore).delete(SID, 7L);
        verify(sessionStore, never()).rotate(anyString(), anyString(), anyString(), any(), any());
    }

    // ===== 로그아웃 =====

    @Test
    @DisplayName("로그아웃: 세션 삭제 + Access Token 을 남은 유효시간(5분)만큼 블랙리스트")
    void logoutDeletesSessionAndBlacklists() {
        LoginUser user = new LoginUser(7L, "김직원", UserRole.USER, SID, "jti-1", NOW.plus(Duration.ofMinutes(5)));

        service.logout(user, CLIENT);

        verify(sessionStore).delete(SID, 7L);
        verify(sessionStore).blacklist("jti-1", Duration.ofMinutes(5));
        verify(recorder).logout(7L, CLIENT); // 접속기록 LOGOUT (T01-08)
    }

    @Test
    @DisplayName("비밀번호 변경이 필요한 세션은 재발급된 Access Token 에도 변경 필요 표시가 유지된다 (T01-06)")
    void refreshKeepsPasswordChangeFlag() {
        givenExpiredAccessToken();
        given(sessionStore.find(SID)).willReturn(Optional.of(new StoredSession(SID, 7L, UserRole.USER, "김직원",
                NOW.minusSeconds(60), true)));
        given(sessionStore.rotate(eq(SID), anyString(), anyString(), any(), any())).willReturn(RotationResult.ROTATED);
        given(jwtProvider.createAccessToken(7L, UserRole.USER, SID, "김직원", true)).willReturn("new-at");
        given(jwtProvider.parse("new-at")).willReturn(claims("jti-new"));

        AuthOutcome outcome = service.authenticate("expired", RT, CLIENT);

        assertThat(outcome.newAccessToken()).isEqualTo("new-at");
        verify(jwtProvider).createAccessToken(7L, UserRole.USER, SID, "김직원", true);
    }

    private void givenExpiredAccessToken() {
        given(jwtProvider.parse("expired")).willThrow(new TokenValidationException(TokenValidationException.Reason.EXPIRED, "x"));
    }

    private void givenNewAccessToken() {
        given(jwtProvider.createAccessToken(7L, UserRole.USER, SID, "김직원", false)).willReturn("new-at");
        given(jwtProvider.parse("new-at")).willReturn(claims("jti-new"));
    }

    private static AccessTokenClaims claims(String jti) {
        return new AccessTokenClaims(7L, UserRole.USER, SID, "김직원", jti, NOW.minusSeconds(60), NOW.plusSeconds(840));
    }

    private static StoredSession session(Instant loginAt) {
        return new StoredSession(SID, 7L, UserRole.USER, "김직원", loginAt);
    }
}
