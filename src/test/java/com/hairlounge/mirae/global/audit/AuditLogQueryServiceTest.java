package com.hairlounge.mirae.global.audit;

import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link AuditLogQueryService} 단위 테스트 — 기간 규칙(기본 7일·한쪽만 400·역순 400·3개월 초과 400), 조건 정리, 상세 변환. (T08-02)
 */
class AuditLogQueryServiceTest {

    /** 2026-12-08 00:30 한국 시간 (= 12-07 15:30 UTC) — 한국 날짜가 UTC 날짜보다 하루 앞선 시각 */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T15:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final PageRequest PAGE = new PageRequest(0, 20);

    private final AuditLogMapper mapper = mock(AuditLogMapper.class);
    private final AuditLogQueryService service = new AuditLogQueryService(mapper, JsonMapper.builder().build(), CLOCK);

    @Test
    @DisplayName("기간을 비우면 최근 7일(한국 날짜 오늘 포함) — [12-02 00:00, 12-09 00:00) 한국 시간")
    void defaultPeriod() {
        service.search(null, null, null, null, null, null, PAGE);

        AuditLogSearchCondition cond = captured();
        assertThat(cond.fromInclusive()).isEqualTo(BusinessTime.startOf(TODAY.minusDays(6)));
        assertThat(cond.toExclusive()).isEqualTo(BusinessTime.startOf(TODAY.plusDays(1)));
    }

    @Test
    @DisplayName("기간 지정: 종료일 다음 날 00:00 까지, 아이디는 앞뒤 공백 제거(공백뿐이면 조건 없음), 행위·대상 그대로")
    void conditions() {
        service.search(LocalDate.of(2026, 9, 8), TODAY, "  staff01 ", AuditAction.CANCEL, AuditTargetType.SALES_ORDER, 5L, PAGE);
        AuditLogSearchCondition cond = captured();
        assertThat(cond.fromInclusive()).isEqualTo(BusinessTime.startOf(LocalDate.of(2026, 9, 8)));
        assertThat(cond.toExclusive()).isEqualTo(BusinessTime.startOf(LocalDate.of(2026, 12, 9)));
        assertThat(cond.loginId()).isEqualTo("staff01");
        assertThat(cond.action()).isEqualTo(AuditAction.CANCEL);
        assertThat(cond.targetType()).isEqualTo(AuditTargetType.SALES_ORDER);
        assertThat(cond.targetId()).isEqualTo(5L);

        service.search(null, null, "   ", null, null, null, PAGE);
        assertThat(captured().loginId()).isNull();
    }

    @Test
    @DisplayName("한쪽 날짜만 → 400 (빠진 쪽 항목), 시작일 > 종료일 → 400 from, 3개월 초과 → 400 to — 조회하지 않는다")
    void periodRules() {
        assertInvalid(() -> service.search(TODAY, null, null, null, null, null, PAGE), "to");
        assertInvalid(() -> service.search(null, TODAY, null, null, null, null, PAGE), "from");
        assertInvalid(() -> service.search(TODAY, TODAY.minusDays(1), null, null, null, null, PAGE), "from");
        assertInvalid(() -> service.search(LocalDate.of(2026, 9, 7), TODAY, null, null, null, null, PAGE), "to");
        verifyNoInteractions(mapper);
    }

    @Test
    @DisplayName("딱 3개월(09-08 ~ 12-08)과 같은 날 하루는 허용")
    void periodEdges() {
        service.search(LocalDate.of(2026, 9, 8), TODAY, null, null, null, null, PAGE);
        service.search(TODAY, TODAY, null, null, null, null, PAGE);
        verify(mapper, org.mockito.Mockito.times(2)).count(any());
    }

    @Test
    @DisplayName("상세 JSON 문자열 → 객체(중첩 그대로), 상세 없으면 null, 0건이면 목록 조회를 하지 않는다")
    void detailConverted() {
        OffsetDateTime t = OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC);
        given(mapper.count(any())).willReturn(2L);
        given(mapper.search(any(), anyInt(), anyLong())).willReturn(List.of(
                new AuditLogRow(2L, t, 7L, "admin1", "관리자", AuditAction.CHANGE_ROLE, AuditTargetType.USER, 9L,
                        "{\"target\": {\"loginId\": \"staff01\"}, \"changes\": {\"role\": {\"before\": \"USER\", \"after\": \"ADMIN\"}}}", "127.0.0.1"),
                new AuditLogRow(1L, t, null, null, null, AuditAction.PURGE_LOG, AuditTargetType.AUDIT_LOG, null, null, null)));

        PageResponse<AuditLogResponse> page = service.search(null, null, null, null, null, null, PAGE);

        assertThat(page.totalElements()).isEqualTo(2);
        AuditLogResponse first = page.content().getFirst();
        assertThat(first.detail()).containsEntry("target", Map.of("loginId", "staff01"))
                .containsEntry("changes", Map.of("role", Map.of("before", "USER", "after", "ADMIN")));
        assertThat(first.loginId()).isEqualTo("admin1");
        assertThat(first.userName()).isEqualTo("관리자");
        assertThat(page.content().get(1).detail()).isNull();

        given(mapper.count(any())).willReturn(0L);
        org.mockito.Mockito.clearInvocations(mapper);
        assertThat(service.search(null, null, null, null, null, null, PAGE).content()).isEmpty();
        verify(mapper, never()).search(any(), anyInt(), anyLong());
    }

    private AuditLogSearchCondition captured() {
        ArgumentCaptor<AuditLogSearchCondition> cond = ArgumentCaptor.forClass(AuditLogSearchCondition.class);
        verify(mapper, org.mockito.Mockito.atLeastOnce()).count(cond.capture());
        return cond.getValue();
    }

    private static void assertInvalid(ThrowingCallable call, String field) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
            assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly(field);
        });
    }
}
