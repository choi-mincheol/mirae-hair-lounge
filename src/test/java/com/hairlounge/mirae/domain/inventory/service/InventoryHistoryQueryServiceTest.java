package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionSearchCondition;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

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
 * {@link InventoryHistoryQueryService} 단위 테스트 — 조건 정리(검색어 이스케이프, 한국 날짜 → 시각 범위), 기간 검증, 0건 생략, 한 건 404. (T05-03)
 */
class InventoryHistoryQueryServiceTest {

    private static final ZoneOffset KST = ZoneOffset.ofHours(9);

    private final InventoryTransactionMapper mapper = mock(InventoryTransactionMapper.class);
    private final InventoryHistoryQueryService service = new InventoryHistoryQueryService(mapper);

    @Test
    @DisplayName("조건 정리: 검색어 이스케이프, 기간은 [시작일 00:00, 종료일 다음 날 00:00) 한국 시간, 페이지 크기·위치 그대로")
    void searchCondition() {
        InventoryTransactionSearchCondition expected = new InventoryTransactionSearchCondition("50\\%", 22L, InventoryTxnType.INBOUND,
                OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, KST), OffsetDateTime.of(2026, 12, 4, 0, 0, 0, 0, KST));
        given(mapper.count(expected)).willReturn(25L);
        given(mapper.search(expected, 10, 20)).willReturn(List.of());

        var page = service.search("50%", 22L, InventoryTxnType.INBOUND, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), new PageRequest(2, 10));

        assertThat(page.totalElements()).isEqualTo(25);
        verify(mapper).search(expected, 10, 20);
        assertThat(expected.fromInclusive().toInstant()).as("DB(UTC) 기준으로는 전날 15:00")
                .isEqualTo(OffsetDateTime.of(2026, 11, 30, 15, 0, 0, 0, ZoneOffset.UTC).toInstant());
    }

    @Test
    @DisplayName("조건 없음: 모두 null(공백 검색어 포함) / 0건이면 목록 조회 생략")
    void emptyConditionAndZero() {
        InventoryTransactionSearchCondition none = new InventoryTransactionSearchCondition(null, null, null, null, null);
        given(mapper.count(none)).willReturn(0L);

        var page = service.search("  ", null, null, null, null, new PageRequest(0, 20));

        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).isZero();
        verify(mapper, never()).search(any(), anyInt(), anyLong());
    }

    @Test
    @DisplayName("기간 한쪽만: 검증 없이 그쪽만 조건 (시작일만 → 끝 없음, 종료일만 → 처음부터)")
    void oneSidedPeriod() {
        service.search(null, null, null, LocalDate.of(2020, 1, 1), null, new PageRequest(0, 20));
        service.search(null, null, null, null, LocalDate.of(2030, 1, 1), new PageRequest(0, 20));

        verify(mapper).count(new InventoryTransactionSearchCondition(null, null, null, OffsetDateTime.of(2020, 1, 1, 0, 0, 0, 0, KST), null));
        verify(mapper).count(new InventoryTransactionSearchCondition(null, null, null, null, OffsetDateTime.of(2030, 1, 2, 0, 0, 0, 0, KST)));
    }

    @Test
    @DisplayName("기간 검증 400: 시작일 > 종료일(from) / 1년 초과(to) — 정확히 1년·같은 날은 통과, 오류면 조회 안 함")
    void periodValidation() {
        expectInvalid(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 2), "from", "시작일은 종료일보다 늦을 수 없습니다.");
        expectInvalid(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 2), "to", "조회 기간은 최대 1년입니다.");
        verifyNoInteractions(mapper);

        service.search(null, null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), new PageRequest(0, 20));
        service.search(null, null, null, LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 3), new PageRequest(0, 20));
        verify(mapper, org.mockito.Mockito.times(2)).count(any());
    }

    @Test
    @DisplayName("한 건: 없으면 404 RESOURCE_NOT_FOUND(재고 이력 문구)")
    void detailNotFound() {
        given(mapper.findById(9L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(9L))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
                    assertThat(e.getMessage()).isEqualTo("요청한 재고 이력을 찾을 수 없습니다.");
                });
    }

    private void expectInvalid(LocalDate from, LocalDate to, String field, String reason) {
        assertThatThrownBy(() -> service.search(null, null, null, from, to, new PageRequest(0, 20)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).containsExactly(new FieldErrorDetail(field, reason));
                });
    }
}
