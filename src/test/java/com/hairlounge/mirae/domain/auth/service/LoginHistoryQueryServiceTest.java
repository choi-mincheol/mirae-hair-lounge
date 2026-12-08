package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.domain.auth.dto.LoginHistoryResponse;
import com.hairlounge.mirae.domain.auth.dto.RepeatedLoginFailureResponse;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistoryMapper;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistoryRow;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistorySearchCondition;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link LoginHistoryQueryService} 단위 테스트 — 기간 규칙(기본 30일·한쪽만·역순·3개월), 조건 정리, 없는 아이디 가리기,
 * 반복 실패 기준 = 잠금 기준 설정값. (T08-02b)
 */
class LoginHistoryQueryServiceTest {

    /** 2026-12-08 00:30 한국 시간 (= 12-07 15:30 UTC) */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T15:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final PageRequest PAGE = new PageRequest(0, 20);
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC);

    private final LoginHistoryMapper mapper = mock(LoginHistoryMapper.class);
    /** 잠금 기준 7회 (기본 5 와 다르게 — 설정값을 따르는지 확인) */
    private final AuthProperties properties = new AuthProperties(7, Duration.ofMinutes(30), 20, Duration.ZERO,
            Duration.ofMinutes(30), false, Duration.ofHours(12), 2, Duration.ofSeconds(10));
    private final LoginHistoryQueryService service = new LoginHistoryQueryService(mapper, properties, CLOCK);

    @Test
    @DisplayName("기간을 비우면 최근 30일(한국 날짜 오늘 포함) — [11-09 00:00, 12-09 00:00) 한국 시간")
    void defaultPeriod() {
        service.search(null, null, null, null, null, PAGE);

        LoginHistorySearchCondition cond = captured();
        assertThat(cond.fromInclusive()).isEqualTo(BusinessTime.startOf(TODAY.minusDays(29)));
        assertThat(cond.toExclusive()).isEqualTo(BusinessTime.startOf(TODAY.plusDays(1)));
    }

    @Test
    @DisplayName("조건: 아이디·IP 앞뒤 공백 제거(공백뿐이면 조건 없음), 이벤트 그대로, 종료일 다음 날 00:00 까지")
    void conditions() {
        service.search(TODAY.minusDays(1), TODAY, "  staff01 ", LoginEventType.LOGIN_FAIL, " 10.0.0.1 ", PAGE);
        LoginHistorySearchCondition cond = captured();
        assertThat(cond.loginId()).isEqualTo("staff01");
        assertThat(cond.clientIp()).isEqualTo("10.0.0.1");
        assertThat(cond.eventType()).isEqualTo(LoginEventType.LOGIN_FAIL);
        assertThat(cond.toExclusive()).isEqualTo(BusinessTime.startOf(TODAY.plusDays(1)));
        assertThat(cond.toString()).doesNotContain("staff01");

        service.search(null, null, "  ", null, "   ", PAGE);
        assertThat(captured().loginId()).isNull();
        assertThat(captured().clientIp()).isNull();
    }

    @Test
    @DisplayName("기간 규칙(목록·반복 실패 같음): 한쪽만 400, 시작일 > 종료일 400, 3개월 초과 400 — 조회하지 않음 / 딱 3개월은 허용")
    void periodRules() {
        assertInvalid(() -> service.search(TODAY, null, null, null, null, PAGE), "to");
        assertInvalid(() -> service.search(null, TODAY, null, null, null, PAGE), "from");
        assertInvalid(() -> service.search(TODAY, TODAY.minusDays(1), null, null, null, PAGE), "from");
        assertInvalid(() -> service.search(LocalDate.of(2026, 9, 7), TODAY, null, null, null, PAGE), "to");
        assertInvalid(() -> service.repeatedFailures(TODAY, null), "to");
        assertInvalid(() -> service.repeatedFailures(LocalDate.of(2026, 9, 7), TODAY), "to");
        verifyNoInteractions(mapper);

        service.search(LocalDate.of(2026, 9, 8), TODAY, null, null, null, PAGE);
        verify(mapper).count(any());
    }

    @Test
    @DisplayName("목록: 등록된 계정은 아이디 원문·이름, 없는 아이디 시도는 가린 아이디(pa****)·registered=false, 실패 사유 그대로 / 0건이면 목록 조회 안 함")
    void masksUnknownLoginIds() {
        given(mapper.count(any())).willReturn(2L);
        given(mapper.search(any(), anyInt(), anyLong())).willReturn(List.of(
                new LoginHistoryRow(2L, T, 7L, "staff01", "김직원", LoginEventType.LOGIN_SUCCESS, null, "10.0.0.1", "ua"),
                new LoginHistoryRow(1L, T, null, "pass1234!", null, LoginEventType.LOGIN_FAIL, LoginFailReason.BAD_CREDENTIALS, "10.0.0.2", null)));

        List<LoginHistoryResponse> content = service.search(null, null, null, null, null, PAGE).content();

        assertThat(content).extracting(LoginHistoryResponse::loginId, LoginHistoryResponse::registered, LoginHistoryResponse::userName)
                .containsExactly(org.assertj.core.api.Assertions.tuple("staff01", true, "김직원"),
                        org.assertj.core.api.Assertions.tuple("pa****", false, null));
        assertThat(content.get(1).failReason()).isEqualTo(LoginFailReason.BAD_CREDENTIALS);
        assertThat(content.toString()).doesNotContain("pass1234!");

        given(mapper.count(any())).willReturn(0L);
        org.mockito.Mockito.clearInvocations(mapper);
        assertThat(service.search(null, null, null, null, null, PAGE).content()).isEmpty();
        verify(mapper, never()).search(any(), anyInt(), anyLong());
    }

    @Test
    @DisplayName("반복 실패: 기준 = 잠금 기준 설정값(7), 최대 20개, 같은 기간 — 없는 아이디는 가리고 등록된 계정은 원문")
    void repeatedFailures() {
        given(mapper.repeatedFailures(any(), any(), anyInt(), anyInt())).willReturn(List.of(
                new RepeatedLoginFailureResponse("staff01", true, 9, 2, T, T, true),
                new RepeatedLoginFailureResponse("Secret!pw", false, 7, 1, T, T, false)));

        List<RepeatedLoginFailureResponse> rows = service.repeatedFailures(null, null);

        verify(mapper).repeatedFailures(eq(BusinessTime.startOf(TODAY.minusDays(29))), eq(BusinessTime.startOf(TODAY.plusDays(1))),
                eq(7), eq(20));
        assertThat(rows).extracting(RepeatedLoginFailureResponse::loginId).containsExactly("staff01", "Se****");
        assertThat(rows.get(1).failCount()).isEqualTo(7);
    }

    private LoginHistorySearchCondition captured() {
        ArgumentCaptor<LoginHistorySearchCondition> cond = ArgumentCaptor.forClass(LoginHistorySearchCondition.class);
        verify(mapper, atLeastOnce()).count(cond.capture());
        return cond.getValue();
    }

    private static void assertInvalid(ThrowingCallable call, String field) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
            assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly(field);
        });
    }
}
