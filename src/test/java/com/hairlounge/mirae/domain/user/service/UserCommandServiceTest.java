package com.hairlounge.mirae.domain.user.service;

import java.util.Map;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.TemporaryPasswordResponse;
import com.hairlounge.mirae.domain.user.dto.UserCreateRequest;
import com.hairlounge.mirae.domain.user.dto.UserCreateResponse;
import com.hairlounge.mirae.domain.user.dto.UserUpdateRequest;
import com.hairlounge.mirae.domain.user.mapper.PasswordHistoryMapper;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link UserCommandService} 단위 테스트. (T02-02 — Mapper·세션 저장소·임시 비밀번호 생성기는 Mock)
 */
class UserCommandServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T01:00:00Z");
    private static final OffsetDateTime NOW_ODT = NOW.atOffset(ZoneOffset.UTC);
    private static final long ACTOR = 1L;

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PasswordHistoryMapper historyMapper = mock(PasswordHistoryMapper.class);
    private final TemporaryPasswordGenerator generator = mock(TemporaryPasswordGenerator.class);
    private final LoginSessionManager sessionManager = mock(LoginSessionManager.class);
    @SuppressWarnings("deprecation")
    private final PasswordEncoder encoder = NoOpPasswordEncoder.getInstance();
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final UserCommandService service = new UserCommandService(userMapper, historyMapper, encoder, generator,
            sessionManager, auditLogger, Clock.fixed(NOW, ZoneOffset.UTC));

    // ===== 등록 =====

    @Test
    @DisplayName("등록: 임시 비밀번호 해시 저장, 첫 로그인 변경 강제, 등록자 기록, 이름 앞뒤 공백 제거, 응답에 임시 비밀번호")
    void create() {
        given(userMapper.findByLoginId("staff01")).willReturn(Optional.empty());
        given(generator.generate("staff01")).willReturn("Tmp#Pass2345");
        // MyBatis 가 생성된 ID 를 채우는 동작을 흉내 낸다
        org.mockito.BDDMockito.willAnswer(inv -> {
            inv.<UserInsertParam>getArgument(0).setUserId(9L);
            return 1;
        }).given(userMapper).insert(any());

        UserCreateResponse response = service.create(ACTOR, new UserCreateRequest("staff01", " 김직원 ", UserRole.USER));

        ArgumentCaptor<UserInsertParam> param = ArgumentCaptor.forClass(UserInsertParam.class);
        verify(userMapper).insert(param.capture());
        assertThat(param.getValue().getLoginId()).isEqualTo("staff01");
        assertThat(param.getValue().getPasswordHash()).isEqualTo("Tmp#Pass2345"); // NoOp 인코더 — 실제 앱은 BCrypt
        assertThat(param.getValue().getUserName()).isEqualTo("김직원");
        assertThat(param.getValue().getRole()).isEqualTo(UserRole.USER);
        assertThat(param.getValue().isMustChangePassword()).isTrue();
        assertThat(param.getValue().getCreatedBy()).isEqualTo(ACTOR);
        assertThat(response.userId()).isEqualTo(9L);
        assertThat(response.temporaryPassword()).isEqualTo("Tmp#Pass2345");
        assertThat(response.toString()).doesNotContain("Tmp#Pass2345");
    }

    @Test
    @DisplayName("등록: 이미 있는 아이디는 409 LOGIN_ID_DUPLICATED, 동시 등록으로 DB 중복 오류가 나도 409")
    void createDuplicate() {
        given(userMapper.findByLoginId("admin")).willReturn(Optional.of(user(9L, UserRole.ADMIN, UserStatus.ACTIVE)));
        assertCode(() -> service.create(ACTOR, new UserCreateRequest("admin", "중복", UserRole.USER)), ErrorCode.LOGIN_ID_DUPLICATED);
        verify(userMapper, never()).insert(any());

        given(userMapper.findByLoginId("race01")).willReturn(Optional.empty());
        given(generator.generate("race01")).willReturn("Tmp#Pass2345");
        willThrow(new DuplicateKeyException("uk")).given(userMapper).insert(any());
        assertCode(() -> service.create(ACTOR, new UserCreateRequest("race01", "경쟁", UserRole.USER)), ErrorCode.LOGIN_ID_DUPLICATED);
    }

    // ===== 수정 =====

    @Test
    @DisplayName("잠금 해제(LOCKED → ACTIVE): 실패 횟수·잠금 시각 비움, 세션 종료 (M02 F-USER-04)")
    void unlock() {
        givenUser(user(7L, UserRole.USER, UserStatus.LOCKED));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));

        service.update(ACTOR, 7L, new UserUpdateRequest(null, null, UserStatus.ACTIVE));

        verify(userMapper).updateByAdmin(7L, null, null, UserStatus.ACTIVE, true, NOW_ODT, ACTOR);
        verify(sessionManager).endAllForUser(7L, null);
    }

    @Test
    @DisplayName("역할 변경: 대상 세션 모두 종료 (토큰의 역할이 바로 반영되도록)")
    void roleChangeEndsSessions() {
        givenUser(user(7L, UserRole.USER, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));

        service.update(ACTOR, 7L, new UserUpdateRequest(null, UserRole.ADMIN, null));

        verify(userMapper).updateByAdmin(7L, null, UserRole.ADMIN, null, false, NOW_ODT, ACTOR);
        verify(sessionManager).endAllForUser(7L, null);
    }

    @Test
    @DisplayName("이름만 변경: 관리자 행 잠금·세션 종료 없음, 앞뒤 공백 제거")
    void nameOnly() {
        givenUser(user(7L, UserRole.USER, UserStatus.ACTIVE));

        service.update(ACTOR, 7L, new UserUpdateRequest(" 새이름 ", null, null));

        verify(userMapper).updateByAdmin(7L, "새이름", null, null, false, NOW_ODT, ACTOR);
        verify(userMapper, never()).lockActiveAdmins();
        verifyNoInteractions(sessionManager);
    }

    @Test
    @DisplayName("값이 그대로인 역할·상태는 변경으로 보지 않음 → 세션 유지, 잠금 해제 처리 없음")
    void sameValuesAreNoChange() {
        givenUser(user(7L, UserRole.USER, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));

        service.update(ACTOR, 7L, new UserUpdateRequest(null, UserRole.USER, UserStatus.ACTIVE));

        verify(userMapper).updateByAdmin(7L, null, UserRole.USER, null, false, NOW_ODT, ACTOR);
        verifyNoInteractions(sessionManager);
    }

    @Test
    @DisplayName("마지막 관리자: 일반 사용자로 변경·비활성화 모두 409 LAST_ADMIN_REQUIRED, 아무것도 바꾸지 않음 (M02 시나리오 3)")
    void lastAdmin() {
        givenUser(user(2L, UserRole.ADMIN, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(2L));

        assertCode(() -> service.update(ACTOR, 2L, new UserUpdateRequest(null, UserRole.USER, null)), ErrorCode.LAST_ADMIN_REQUIRED);
        assertCode(() -> service.update(ACTOR, 2L, new UserUpdateRequest(null, null, UserStatus.DISABLED)), ErrorCode.LAST_ADMIN_REQUIRED);
        verify(userMapper, never()).updateByAdmin(anyLong(), any(), any(), any(), anyBoolean(), any(), anyLong());
        verifyNoInteractions(sessionManager);
    }

    @Test
    @DisplayName("관리자가 2명 이상이면 다른 관리자를 일반 사용자로 바꿀 수 있다 (관리자 행 잠금 후 판단)")
    void demoteWhenAnotherAdminExists() {
        givenUser(user(2L, UserRole.ADMIN, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L, 2L));

        service.update(ACTOR, 2L, new UserUpdateRequest(null, UserRole.USER, null));

        InOrder order = inOrder(userMapper);
        order.verify(userMapper).lockActiveAdmins();   // 대상 조회보다 먼저 잠근다
        order.verify(userMapper).findById(2L);
        order.verify(userMapper).updateByAdmin(2L, null, UserRole.USER, null, false, NOW_ODT, ACTOR);
    }

    @Test
    @DisplayName("이미 비활성인 관리자는 관리자 수에 영향 없음 — 일반 사용자로 바꿔도 마지막 관리자 검사에 걸리지 않음")
    void disabledAdminDoesNotCount() {
        givenUser(user(3L, UserRole.ADMIN, UserStatus.DISABLED));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));

        service.update(ACTOR, 3L, new UserUpdateRequest(null, UserRole.USER, null));

        verify(userMapper).updateByAdmin(3L, null, UserRole.USER, null, false, NOW_ODT, ACTOR);
    }

    @Test
    @DisplayName("본인 계정: 역할 변경·비활성화는 409 SELF_CHANGE_NOT_ALLOWED, 이름 변경은 가능")
    void selfChange() {
        givenUser(user(ACTOR, UserRole.ADMIN, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(ACTOR, 2L));

        assertCode(() -> service.update(ACTOR, ACTOR, new UserUpdateRequest(null, UserRole.USER, null)), ErrorCode.SELF_CHANGE_NOT_ALLOWED);
        assertCode(() -> service.update(ACTOR, ACTOR, new UserUpdateRequest(null, null, UserStatus.DISABLED)), ErrorCode.SELF_CHANGE_NOT_ALLOWED);
        service.update(ACTOR, ACTOR, new UserUpdateRequest("최대표", null, null));
        verify(userMapper).updateByAdmin(ACTOR, "최대표", null, null, false, NOW_ODT, ACTOR);
    }

    @Test
    @DisplayName("입력 오류 400: 바꿀 항목 없음, LOCKED 지정 / 없는 사용자 404")
    void invalidUpdate() {
        assertCode(() -> service.update(ACTOR, 7L, new UserUpdateRequest(null, null, null)), ErrorCode.INVALID_INPUT);
        assertCode(() -> service.update(ACTOR, 7L, new UserUpdateRequest(null, null, UserStatus.LOCKED)), ErrorCode.INVALID_INPUT);
        given(userMapper.findById(8L)).willReturn(Optional.empty());
        assertCode(() -> service.update(ACTOR, 8L, new UserUpdateRequest("x", null, null)), ErrorCode.USER_NOT_FOUND);
    }

    // ===== 비밀번호 초기화 =====

    @Test
    @DisplayName("초기화: 임시 비밀번호 저장 → 이전 해시 이력 보관 → 이력 2개 정리 → 대상 세션 모두 종료 (M02 F-USER-05)")
    void resetPassword() {
        AppUser target = user(7L, UserRole.USER, UserStatus.LOCKED);
        givenUser(target);
        given(generator.generate("user7")).willReturn("Tmp#Pass2345");

        TemporaryPasswordResponse response = service.resetPassword(ACTOR, 7L);

        InOrder order = inOrder(userMapper, historyMapper, sessionManager);
        order.verify(userMapper).resetPasswordByAdmin(7L, "Tmp#Pass2345", NOW_ODT, ACTOR);
        order.verify(historyMapper).insert(7L, target.passwordHash(), target.passwordChangedAt());
        order.verify(historyMapper).deleteOlderThan(7L, 2);
        order.verify(sessionManager).endAllForUser(7L, null);
        assertThat(response.temporaryPassword()).isEqualTo("Tmp#Pass2345");
        assertThat(response.toString()).doesNotContain("Tmp#Pass2345");
    }

    @Test
    @DisplayName("초기화: 본인 계정 409 (내 비밀번호 변경 메뉴 사용), 없는 사용자 404")
    void resetPasswordRejected() {
        assertCode(() -> service.resetPassword(ACTOR, ACTOR), ErrorCode.SELF_CHANGE_NOT_ALLOWED);
        given(userMapper.findById(8L)).willReturn(Optional.empty());
        assertCode(() -> service.resetPassword(ACTOR, 8L), ErrorCode.USER_NOT_FOUND);
        verify(userMapper, never()).resetPasswordByAdmin(anyLong(), any(), any(), anyLong());
        verifyNoInteractions(sessionManager);
    }

    // ===== 감사 로그 (T08-01) =====

    @Test
    @DisplayName("감사 로그 등록: CREATE · 대상 아이디·이름·역할, 임시 비밀번호·해시는 상세 어디에도 없다")
    void auditCreate() {
        given(userMapper.findByLoginId("staff01")).willReturn(Optional.empty());
        given(generator.generate("staff01")).willReturn("Tmp#Pass2345");
        org.mockito.BDDMockito.willAnswer(inv -> {
            inv.<UserInsertParam>getArgument(0).setUserId(9L);
            return 1;
        }).given(userMapper).insert(any());

        service.create(ACTOR, new UserCreateRequest("staff01", " 김직원 ", UserRole.USER));

        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(AuditAction.CREATE), eq(AuditTargetType.USER), eq(9L), detail.capture());
        assertThat(detail.getValue().toMap()).containsEntry("target", Map.of("loginId", "staff01", "userName", "김직원"))
                .containsEntry("role", UserRole.USER);
        assertThat(detail.getValue().toMap().toString()).doesNotContain("Tmp#Pass2345");
    }

    @Test
    @DisplayName("감사 로그 수정: 역할 변경은 CHANGE_ROLE(전→후), 세션 종료보다 먼저 기록")
    void auditRoleChangeBeforeSessions() {
        givenUser(user(7L, UserRole.USER, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));

        service.update(ACTOR, 7L, new UserUpdateRequest(null, UserRole.ADMIN, null));

        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        InOrder order = inOrder(auditLogger, sessionManager);
        order.verify(auditLogger).record(eq(ACTOR), eq(AuditAction.CHANGE_ROLE), eq(AuditTargetType.USER), eq(7L), detail.capture());
        order.verify(sessionManager).endAllForUser(7L, null);
        assertThat(detail.getValue().toMap()).containsEntry("target", Map.of("loginId", "user7"))
                .containsEntry("changes", Map.of("role", pair(UserRole.USER, UserRole.ADMIN)));
    }

    @Test
    @DisplayName("감사 로그 수정: 잠긴 계정 → 정상은 UNLOCK, 비활성화·이름 변경은 UPDATE (바뀐 항목만)")
    void auditUnlockAndUpdate() {
        givenUser(user(7L, UserRole.USER, UserStatus.LOCKED));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));
        service.update(ACTOR, 7L, new UserUpdateRequest(null, null, UserStatus.ACTIVE));
        ArgumentCaptor<AuditChanges> unlock = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(AuditAction.UNLOCK), eq(AuditTargetType.USER), eq(7L), unlock.capture());
        assertThat(unlock.getValue().toMap()).containsEntry("changes", Map.of("status", pair(UserStatus.LOCKED, UserStatus.ACTIVE)));

        givenUser(user(8L, UserRole.USER, UserStatus.ACTIVE));
        service.update(ACTOR, 8L, new UserUpdateRequest(" 새이름 ", null, UserStatus.DISABLED));
        ArgumentCaptor<AuditChanges> update = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(AuditAction.UPDATE), eq(AuditTargetType.USER), eq(8L), update.capture());
        assertThat(update.getValue().toMap()).containsEntry("changes", Map.of(
                "userName", pair("사용자8", "새이름"), "status", pair(UserStatus.ACTIVE, UserStatus.DISABLED)));
    }

    @Test
    @DisplayName("감사 로그 수정: 실제로 바뀐 항목이 없으면(같은 이름·역할·상태) 기록하지 않는다")
    void auditSkipsNoChange() {
        givenUser(user(7L, UserRole.USER, UserStatus.ACTIVE));
        given(userMapper.lockActiveAdmins()).willReturn(List.of(1L));

        service.update(ACTOR, 7L, new UserUpdateRequest("사용자7", UserRole.USER, UserStatus.ACTIVE));

        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 초기화: RESET_PASSWORD(잠금 → 정상) — 세션 종료보다 먼저, 기록이 실패하면 세션을 건드리지 않고 예외(업무 롤백)")
    void auditResetPassword() {
        givenUser(user(7L, UserRole.USER, UserStatus.LOCKED));
        given(generator.generate("user7")).willReturn("Tmp#Pass2345");

        service.resetPassword(ACTOR, 7L);

        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        InOrder order = inOrder(auditLogger, sessionManager);
        order.verify(auditLogger).record(eq(ACTOR), eq(AuditAction.RESET_PASSWORD), eq(AuditTargetType.USER), eq(7L), detail.capture());
        order.verify(sessionManager).endAllForUser(7L, null);
        assertThat(detail.getValue().toMap().toString()).doesNotContain("Tmp#Pass2345").doesNotContain("old-hash");

        givenUser(user(8L, UserRole.USER, UserStatus.ACTIVE));
        given(generator.generate("user8")).willReturn("Tmp#Pass2346");
        willThrow(new IllegalStateException("audit down")).given(auditLogger)
                .record(anyLong(), eq(AuditAction.RESET_PASSWORD), any(), eq(8L), any());
        assertThatThrownBy(() -> service.resetPassword(ACTOR, 8L)).isInstanceOf(IllegalStateException.class);
        verify(sessionManager, never()).endAllForUser(8L, null);
    }

    private static Map<String, Object> pair(Object before, Object after) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("before", before);
        map.put("after", after);
        return map;
    }

    private void givenUser(AppUser user) {
        given(userMapper.findById(user.userId())).willReturn(Optional.of(user));
    }

    private static AppUser user(long userId, UserRole role, UserStatus status) {
        return new AppUser(userId, "user" + userId, "{bcrypt}old-hash-" + userId, "사용자" + userId, role, status,
                status == UserStatus.LOCKED ? 5 : 0, status == UserStatus.LOCKED ? NOW_ODT.plusMinutes(30) : null,
                false, NOW_ODT.minusDays(30), null, NOW_ODT, null, NOW_ODT, null);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
