package com.hairlounge.mirae.domain.user.service;

import org.mockito.ArgumentCaptor;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.domain.auth.service.SessionStore;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.MeResponse;
import com.hairlounge.mirae.domain.user.dto.PasswordChangeRequest;
import com.hairlounge.mirae.domain.user.mapper.PasswordHistoryMapper;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.security.PasswordPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link PasswordChangeService} 단위 테스트. (T01-06 — Mapper·세션 저장소는 Mock, 규칙 검사기는 실제 객체)
 *
 * <p>비밀번호 인코더는 비교를 눈으로 따라가기 쉽게 평문 비교(NoOp)를 쓴다. (실제 앱은 BCrypt)</p>
 */
class PasswordChangeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T01:00:00Z");
    private static final OffsetDateTime NOW_ODT = NOW.atOffset(ZoneOffset.UTC);
    private static final String SID = "sid-current";
    private static final String CURRENT = "Old#pass2026";
    private static final String NEW = "New#pass2026";

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PasswordHistoryMapper historyMapper = mock(PasswordHistoryMapper.class);
    private final SessionStore sessionStore = mock(SessionStore.class);
    @SuppressWarnings("deprecation")
    private final PasswordEncoder encoder = NoOpPasswordEncoder.getInstance();
    private final LoginUser loginUser = new LoginUser(7L, "김직원", UserRole.USER, SID, "jti", NOW.plusSeconds(600), true);

    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private PasswordChangeService service;

    @BeforeEach
    void setUp() {
        service = new PasswordChangeService(userMapper, historyMapper, encoder, new PasswordPolicy(), sessionStore,
                auditLogger, Clock.fixed(NOW, ZoneOffset.UTC));
        given(userMapper.findById(7L)).willReturn(Optional.of(user(CURRENT, NOW_ODT.minusDays(10), true)));
    }

    @Test
    @DisplayName("정상 변경: 새 해시 저장 → 이전 해시 이력 보관 → 이력 2개로 정리 → 다른 세션 종료(현재 세션 유지) → 변경 필요 해제")
    void changeSuccess() {
        given(historyMapper.findRecentHashes(7L, 2)).willReturn(List.of());

        service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, NEW, NEW));

        InOrder order = inOrder(userMapper, historyMapper, sessionStore);
        order.verify(userMapper).updatePassword(7L, NEW, NOW_ODT, 7L);
        order.verify(historyMapper).insert(7L, CURRENT, NOW_ODT.minusDays(10));
        order.verify(historyMapper).deleteOlderThan(7L, 2);
        order.verify(sessionStore).deleteAllForUser(7L, SID);
        order.verify(sessionStore).markPasswordChanged(SID);
    }

    @Test
    @DisplayName("감사 로그(T08-01): 본인 변경은 CHANGE_PASSWORD(행위자 = 대상 = 본인) — 세션 종료보다 먼저, 비밀번호·해시 없음 / 실패한 변경은 기록하지 않음")
    void auditChangePassword() {
        given(historyMapper.findRecentHashes(7L, 2)).willReturn(List.of());

        service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, NEW, NEW));

        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        InOrder order = inOrder(auditLogger, sessionStore);
        order.verify(auditLogger).record(eq(7L), eq(AuditAction.CHANGE_PASSWORD), eq(AuditTargetType.USER), eq(7L), detail.capture());
        order.verify(sessionStore).deleteAllForUser(7L, SID);
        assertThat(detail.getValue().toMap()).containsOnlyKeys("target");
        assertThat(detail.getValue().toMap().toString()).doesNotContain(CURRENT).doesNotContain(NEW);

        org.mockito.Mockito.clearInvocations(auditLogger);
        assertThatThrownBy(() -> service.changePassword(loginUser, new PasswordChangeRequest("Wrong#pass1", NEW, NEW)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("이전 변경 시각을 모르면(최초 등록) 이력 시각은 지금으로 저장한다")
    void historyTimeFallsBackToNow() {
        given(userMapper.findById(7L)).willReturn(Optional.of(user(CURRENT, null, true)));

        service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, NEW, NEW));

        verify(historyMapper).insert(7L, CURRENT, NOW_ODT);
    }

    @Test
    @DisplayName("현재 비밀번호가 틀리면 400 CURRENT_PASSWORD_MISMATCH, 아무것도 바꾸지 않음")
    void wrongCurrentPassword() {
        assertCode(() -> service.changePassword(loginUser, new PasswordChangeRequest("Wrong#pw2026", NEW, NEW)),
                ErrorCode.CURRENT_PASSWORD_MISMATCH);
        verify(userMapper, never()).updatePassword(anyLong(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), anyLong());
        verifyNoInteractions(sessionStore);
    }

    @Test
    @DisplayName("새 비밀번호와 확인 입력이 다르면 400 PASSWORD_CONFIRM_MISMATCH")
    void confirmMismatch() {
        assertCode(() -> service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, NEW, NEW + "x")),
                ErrorCode.PASSWORD_CONFIRM_MISMATCH);
    }

    @Test
    @DisplayName("규칙 위반이면 400 PASSWORD_POLICY_VIOLATION + 위반 항목을 모두 errors[] 로 (비밀번호 값은 담지 않음)")
    void policyViolationListsAllReasons() {
        String weak = "kimaaa"; // 짧음·1종류 + 같은 문자 3번 연속

        assertThatThrownBy(() -> service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, weak, weak)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PASSWORD_POLICY_VIOLATION);
                    assertThat(e.getErrors()).hasSize(2)
                            .allSatisfy(err -> {
                                assertThat(err.field()).isEqualTo("newPassword");
                                assertThat(err.reason()).doesNotContain(weak);
                            });
                });
    }

    @Test
    @DisplayName("아이디가 들어간 새 비밀번호는 규칙 위반 (로그인 사용자의 아이디로 검사)")
    void containsLoginId() {
        String withId = "user07#Pass1";

        assertThatThrownBy(() -> service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, withId, withId)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> assertThat(err.reason()).contains("아이디")));
    }

    @Test
    @DisplayName("새 비밀번호가 현재 비밀번호와 같으면 400 PASSWORD_REUSED")
    void sameAsCurrent() {
        assertCode(() -> service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, CURRENT, CURRENT)),
                ErrorCode.PASSWORD_REUSED);
    }

    @Test
    @DisplayName("최근 2개 이력 중 하나와 같으면 400 PASSWORD_REUSED (ISMS A-7)")
    void sameAsHistory() {
        given(historyMapper.findRecentHashes(7L, 2)).willReturn(List.of("Recent#pw2026", NEW));

        assertCode(() -> service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, NEW, NEW)),
                ErrorCode.PASSWORD_REUSED);
        verify(userMapper, never()).updatePassword(anyLong(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), anyLong());
    }

    @Test
    @DisplayName("DB 에 계정이 없으면(비정상) 401 UNAUTHORIZED")
    void userMissing() {
        given(userMapper.findById(7L)).willReturn(Optional.empty());

        assertCode(() -> service.changePassword(loginUser, new PasswordChangeRequest(CURRENT, NEW, NEW)), ErrorCode.UNAUTHORIZED);
        assertCode(() -> service.me(loginUser), ErrorCode.UNAUTHORIZED);
    }

    @Test
    @DisplayName("내 정보: 변경 필요 여부, 90일 경과 여부(경과·미경과·변경 이력 없음)")
    void meReportsExpiry() {
        MeResponse fresh = service.me(loginUser);
        assertThat(fresh.loginId()).isEqualTo("user07");
        assertThat(fresh.mustChangePassword()).isTrue();
        assertThat(fresh.passwordExpired()).isFalse();

        given(userMapper.findById(7L)).willReturn(Optional.of(user(CURRENT, NOW_ODT.minusDays(91), false)));
        assertThat(service.me(loginUser).passwordExpired()).isTrue();

        given(userMapper.findById(7L)).willReturn(Optional.of(user(CURRENT, null, false)));
        assertThat(service.me(loginUser).passwordExpired()).isTrue();
    }

    @Test
    @DisplayName("요청 객체 toString 에 비밀번호가 나오지 않는다 (ISMS L-4)")
    void requestToStringMasks() {
        assertThat(new PasswordChangeRequest(CURRENT, NEW, NEW).toString()).doesNotContain(CURRENT, NEW);
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private static AppUser user(String passwordHash, OffsetDateTime changedAt, boolean mustChange) {
        return new AppUser(7L, "user07", passwordHash, "김직원", UserRole.USER, UserStatus.ACTIVE, 0, null,
                mustChange, changedAt, null, NOW_ODT, null, NOW_ODT, null);
    }
}
