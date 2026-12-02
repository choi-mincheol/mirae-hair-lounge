package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.domain.auth.dto.LoginRequest;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link LoginService} 단위 테스트. (T01-03, Mockito — 업무 규칙만 빠르게 검증)
 *
 * <p>DB·Redis 와 함께 동작하는지(트랜잭션 롤백 여부 포함)는 {@code LoginFlowIntegrationTest} 에서 확인한다.</p>
 */
class LoginServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T01:00:00Z");
    private static final OffsetDateTime NOW_ODT = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);
    private static final String HASH = "{bcrypt}stored";
    private static final String IP = "127.0.0.1";

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
    private final SessionStore sessionStore = mock(SessionStore.class);
    private final JwtProvider jwtProvider = mock(JwtProvider.class);
    private final LoginHistoryRecorder recorder = mock(LoginHistoryRecorder.class);
    private final ClientInfo client = new ClientInfo(IP, "ua");
    private final AuthProperties properties = new AuthProperties(5, Duration.ofMinutes(30), 20, Duration.ZERO,
            Duration.ofMinutes(30), false, Duration.ofHours(12), 2, Duration.ofSeconds(10));

    private LoginService service;

    @BeforeEach
    void setUp() {
        given(passwordEncoder.encode(anyString())).willReturn("{bcrypt}dummy");
        service = new LoginService(userMapper, passwordEncoder, rateLimiter, sessionStore, jwtProvider, properties,
                Clock.fixed(NOW, ZoneOffset.UTC), recorder);
        given(rateLimiter.tryAcquire(anyString())).willReturn(true);
    }

    @Test
    @DisplayName("성공: 실패 횟수 초기화·최근 로그인 기록, Redis 세션 생성(RT 는 해시만), 토큰 발급, 응답에 사용자 요약")
    void loginSuccess() {
        givenUser(user(UserStatus.ACTIVE, 2, null));
        given(passwordEncoder.matches("Right#pw1", HASH)).willReturn(true);
        given(jwtProvider.createAccessToken(eq(1L), eq(UserRole.ADMIN), anyString(), eq("최대표"), eq(true))).willReturn("jwt-token");

        LoginResult result = service.login(new LoginRequest("admin01", "Right#pw1"), IP, "Chrome");

        verify(userMapper).recordLoginSuccess(1L, NOW_ODT);
        ArgumentCaptor<LoginSession> session = ArgumentCaptor.forClass(LoginSession.class);
        verify(sessionStore).create(session.capture());
        assertThat(session.getValue().userId()).isEqualTo(1L);
        assertThat(session.getValue().clientIp()).isEqualTo(IP);
        assertThat(session.getValue().loginAt()).isEqualTo(NOW);
        // Redis 에는 Refresh Token 원문이 아닌 SHA-256 해시가 저장된다
        assertThat(session.getValue().refreshTokenHash()).isEqualTo(SecureTokens.sha256(result.refreshToken()));
        assertThat(session.getValue().refreshTokenHash()).isNotEqualTo(result.refreshToken());
        // Refresh Token 형식: {세션ID}.{난수} (T01-05) — 세션에는 역할·이름도 저장 (DB 없이 재발급)
        assertThat(result.refreshToken()).startsWith(session.getValue().sessionId() + ".");
        assertThat(session.getValue().role()).isEqualTo(UserRole.ADMIN);
        assertThat(session.getValue().userName()).isEqualTo("최대표");
        // Access Token 의 sid = 세션 ID
        verify(jwtProvider).createAccessToken(1L, UserRole.ADMIN, session.getValue().sessionId(), "최대표", true);
        // 비밀번호 변경 필요 표시가 세션에도 저장된다 (재발급 시 유지, T01-06)
        assertThat(session.getValue().mustChangePassword()).isTrue();
        // 접속기록 LOGIN_SUCCESS (T01-08)
        verify(recorder).loginSuccess(1L, "admin01", new ClientInfo(IP, "Chrome"));

        assertThat(result.accessToken()).isEqualTo("jwt-token");
        assertThat(result.response().userId()).isEqualTo(1L);
        assertThat(result.response().userName()).isEqualTo("최대표");
        assertThat(result.response().mustChangePassword()).isTrue();
        assertThat(result.toString()).doesNotContain("jwt-token").doesNotContain(result.refreshToken());
    }

    @Test
    @DisplayName("비밀번호가 틀리면 실패 횟수를 올리고(잠금 기준: 지금+30분) LOGIN_FAILED, 세션·토큰은 만들지 않는다")
    void wrongPasswordIncreasesFailureCount() {
        givenUser(user(UserStatus.ACTIVE, 1, null));
        given(userMapper.findById(1L)).willReturn(Optional.of(user(UserStatus.ACTIVE, 2, null)));

        assertError(() -> service.login(new LoginRequest("admin01", "wrong"), IP, "ua"), ErrorCode.LOGIN_FAILED);

        verify(userMapper).recordLoginFailure(1L, 5, NOW_ODT.plusMinutes(30), NOW_ODT);
        verify(userMapper, never()).recordLoginSuccess(anyLong(), any());
        verifyNoInteractions(sessionStore, jwtProvider);
        verify(recorder).loginFail(1L, "admin01", LoginFailReason.BAD_CREDENTIALS, client);
        verify(recorder, never()).accountLocked(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("이번 실패로 5회에 도달해 잠기면 ACCOUNT_LOCKED")
    void fifthFailureLocksAccount() {
        givenUser(user(UserStatus.ACTIVE, 4, null));
        given(userMapper.findById(1L)).willReturn(Optional.of(user(UserStatus.LOCKED, 5, NOW_ODT.plusMinutes(30))));

        assertError(() -> service.login(new LoginRequest("admin01", "wrong"), IP, "ua"), ErrorCode.ACCOUNT_LOCKED);

        // 접속기록: 이번 실패(BAD_CREDENTIALS) → 잠김(ACCOUNT_LOCKED) 순서로 2건
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(recorder);
        order.verify(recorder).loginFail(1L, "admin01", LoginFailReason.BAD_CREDENTIALS, client);
        order.verify(recorder).accountLocked(1L, "admin01", client);
    }

    @Test
    @DisplayName("잠금 시간이 남은 계정은 비밀번호가 맞아도 ACCOUNT_LOCKED (비밀번호 비교·실패 기록 안 함)")
    void lockedAccountRejectedEvenWithRightPassword() {
        givenUser(user(UserStatus.LOCKED, 5, NOW_ODT.plusMinutes(10)));

        assertError(() -> service.login(new LoginRequest("admin01", "Right#pw1"), IP, "ua"), ErrorCode.ACCOUNT_LOCKED);

        verify(passwordEncoder, never()).matches("Right#pw1", HASH);
        verify(userMapper, never()).recordLoginFailure(anyLong(), any(Integer.class), any(), any());
        verifyNoInteractions(sessionStore);
        verify(recorder).loginFail(1L, "admin01", LoginFailReason.LOCKED, client);
    }

    @Test
    @DisplayName("잠금 시간이 지난 계정은 잠금을 풀고(실패 횟수 0부터) 정상 로그인된다")
    void expiredLockIsReleased() {
        givenUser(user(UserStatus.LOCKED, 5, NOW_ODT.minusSeconds(1)));
        given(passwordEncoder.matches("Right#pw1", HASH)).willReturn(true);
        given(jwtProvider.createAccessToken(anyLong(), any(), anyString(), anyString(), anyBoolean())).willReturn("jwt");

        service.login(new LoginRequest("admin01", "Right#pw1"), IP, "ua");

        verify(userMapper).releaseExpiredLock(1L, NOW_ODT);
        verify(userMapper).recordLoginSuccess(1L, NOW_ODT);
    }

    @Test
    @DisplayName("해제 시각이 없는 잠금은 계속 잠긴 것으로 본다 (안전한 쪽)")
    void lockWithoutUntilStaysLocked() {
        givenUser(user(UserStatus.LOCKED, 5, null));

        assertError(() -> service.login(new LoginRequest("admin01", "Right#pw1"), IP, "ua"), ErrorCode.ACCOUNT_LOCKED);
    }

    @Test
    @DisplayName("없는 아이디는 LOGIN_FAILED 이며, 응답 시간을 맞추기 위해 가짜 해시와 비교를 한 번 수행한다")
    void unknownLoginIdFailsLikeWrongPassword() {
        given(userMapper.findByLoginId("nobody")).willReturn(Optional.empty());

        assertError(() -> service.login(new LoginRequest("nobody", "any"), IP, "ua"), ErrorCode.LOGIN_FAILED);

        verify(passwordEncoder).matches("any", "{bcrypt}dummy");
        verifyNoInteractions(sessionStore, jwtProvider);
        // 없는 아이디도 기록 (사용자 ID 없음)
        verify(recorder).loginFail(null, "nobody", LoginFailReason.BAD_CREDENTIALS, client);
    }

    @Test
    @DisplayName("비활성 계정은 비밀번호가 맞아도 LOGIN_FAILED (없는 아이디와 같은 응답)")
    void disabledAccountFailsWithSameError() {
        givenUser(user(UserStatus.DISABLED, 0, null));
        given(passwordEncoder.matches("Right#pw1", HASH)).willReturn(true);

        assertError(() -> service.login(new LoginRequest("admin01", "Right#pw1"), IP, "ua"), ErrorCode.LOGIN_FAILED);

        verify(userMapper, never()).recordLoginSuccess(anyLong(), any());
        verifyNoInteractions(sessionStore, jwtProvider);
        verify(recorder).loginFail(1L, "admin01", LoginFailReason.DISABLED, client);
    }

    @Test
    @DisplayName("IP 요청 제한에 걸리면 사용자를 조회하지도 않고 LOGIN_FAILED")
    void rateLimitedRequestIsRejectedBeforeLookup() {
        given(rateLimiter.tryAcquire(IP)).willReturn(false);

        assertError(() -> service.login(new LoginRequest("admin01", "Right#pw1"), IP, "ua"), ErrorCode.LOGIN_FAILED);

        verifyNoInteractions(userMapper, sessionStore, jwtProvider);
        verify(recorder).loginFail(null, "admin01", LoginFailReason.RATE_LIMITED, client);
    }

    @Test
    @DisplayName("아이디 앞뒤 공백은 제거하고 조회한다")
    void loginIdIsTrimmed() {
        given(userMapper.findByLoginId("admin01")).willReturn(Optional.empty());

        assertError(() -> service.login(new LoginRequest("  admin01 ", "x"), IP, "ua"), ErrorCode.LOGIN_FAILED);

        verify(userMapper).findByLoginId("admin01");
    }

    private void givenUser(AppUser user) {
        given(userMapper.findByLoginId("admin01")).willReturn(Optional.of(user));
    }

    private static AppUser user(UserStatus status, int failedCount, OffsetDateTime lockedUntil) {
        return new AppUser(1L, "admin01", HASH, "최대표", UserRole.ADMIN, status, failedCount, lockedUntil,
                true, null, null, NOW_ODT, null, NOW_ODT, null);
    }

    private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo(expected));
    }
}
