package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistoryMapper;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * {@link LoginHistoryRecorder} 단위 테스트. (T01-08 — Mapper·트랜잭션 관리자는 Mock)
 */
class LoginHistoryRecorderTest {

    private final LoginHistoryMapper mapper = mock(LoginHistoryMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final LoginHistoryRecorder recorder;

    LoginHistoryRecorderTest() {
        given(txManager.getTransaction(any())).willReturn(new SimpleTransactionStatus());
        recorder = new LoginHistoryRecorder(mapper, userMapper, txManager);
    }

    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.1", "Chrome");

    @Test
    @DisplayName("이벤트별 저장값: 성공 / 실패(사유) / 잠김(LOCKED) — 앞뒤 공백 제거")
    void recordsEvents() {
        recorder.loginSuccess(1L, " admin01 ", CLIENT);
        recorder.loginFail(null, "nobody", LoginFailReason.BAD_CREDENTIALS, CLIENT);
        recorder.accountLocked(1L, "admin01", CLIENT);

        verify(mapper).insert(1L, "admin01", LoginEventType.LOGIN_SUCCESS, null, "10.0.0.1", "Chrome");
        verify(mapper).insert(null, "nobody", LoginEventType.LOGIN_FAIL, LoginFailReason.BAD_CREDENTIALS, "10.0.0.1", "Chrome");
        verify(mapper).insert(1L, "admin01", LoginEventType.ACCOUNT_LOCKED, LoginFailReason.LOCKED, "10.0.0.1", "Chrome");
    }

    @Test
    @DisplayName("별도 트랜잭션(REQUIRES_NEW)으로 저장한다 — 로그인 실패로 바깥 트랜잭션이 롤백돼도 기록은 남는다")
    void usesRequiresNew() {
        recorder.loginSuccess(1L, "admin01", CLIENT);

        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(txManager).getTransaction(definition.capture());
        assertThat(definition.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Test
    @DisplayName("길이 제한: 아이디 50자, IP 45자, 브라우저 정보 300자로 자른다")
    void truncatesLongValues() {
        recorder.loginFail(null, "a".repeat(80), LoginFailReason.BAD_CREDENTIALS, new ClientInfo("1".repeat(60), "u".repeat(500)));

        verify(mapper).insert(isNull(), eq("a".repeat(50)), eq(LoginEventType.LOGIN_FAIL), eq(LoginFailReason.BAD_CREDENTIALS),
                eq("1".repeat(45)), eq("u".repeat(300)));
    }

    @Test
    @DisplayName("로그아웃·토큰 재사용은 DB 에서 아이디를 찾아 기록, 계정이 없으면 (unknown)")
    void logoutAndReuseLookUpLoginId() {
        given(userMapper.findById(7L)).willReturn(Optional.of(new AppUser(7L, "user07", "h", "김직원", UserRole.USER,
                UserStatus.ACTIVE, 0, null, false, null, null, OffsetDateTime.now(), null, OffsetDateTime.now(), null)));
        given(userMapper.findById(8L)).willReturn(Optional.empty());

        recorder.logout(7L, CLIENT);
        recorder.tokenReuse(8L, CLIENT);

        verify(mapper).insert(7L, "user07", LoginEventType.LOGOUT, null, "10.0.0.1", "Chrome");
        verify(mapper).insert(8L, "(unknown)", LoginEventType.TOKEN_REUSE, null, "10.0.0.1", "Chrome");
    }

    @Test
    @DisplayName("빈 아이디·빈 IP 는 (unknown) 으로 저장 (NOT NULL 칼럼 저장 실패 방지)")
    void blankValuesFallback() {
        recorder.loginFail(null, " ", LoginFailReason.RATE_LIMITED, new ClientInfo(null, null));

        verify(mapper).insert(null, "(unknown)", LoginEventType.LOGIN_FAIL, LoginFailReason.RATE_LIMITED, "(unknown)", null);
    }

    @Test
    @DisplayName("저장이 실패해도 예외를 밖으로 던지지 않는다 (로그인·로그아웃은 계속 진행)")
    void failureIsSwallowed() {
        willThrow(new DataIntegrityViolationException("db down")).given(mapper)
                .insert(any(), anyString(), any(), any(), anyString(), any());

        assertThatCode(() -> recorder.loginSuccess(1L, "admin01", CLIENT)).doesNotThrowAnyException();
    }
}
