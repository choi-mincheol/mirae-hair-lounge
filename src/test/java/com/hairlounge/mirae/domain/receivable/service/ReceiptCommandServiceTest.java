package com.hairlounge.mirae.domain.receivable.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptCreateRequest;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptInsertParam;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptMapper;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 수금 등록·삭제 서비스 단위 테스트 (T09-01 — F-RCV-02·04, docs/menus/M08-receivable.md).
 *
 * <p>시계는 한국 시간 2026-12-09 10:00 (UTC 01:00) 으로 고정 — 수금일 범위는 한국 날짜 기준이다.</p>
 */
class ReceiptCommandServiceTest {

    private static final long ACTOR = 3L;
    private static final Instant NOW = Instant.parse("2026-12-09T01:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    private final ReceiptMapper mapper = mock(ReceiptMapper.class);
    private final CustomerQueryService customerQueryService = mock(CustomerQueryService.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final ReceiptCommandService service = new ReceiptCommandService(mapper, new ReceiptQueryService(mapper),
            customerQueryService, auditLogger, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("등록: 거래처·수금일·금액·방법·메모(앞뒤 공백 제거)·등록 시각·등록자 저장 → 등록된 수금 응답")
    void create() {
        givenCustomer(10L, CustomerStatus.ACTIVE);
        givenInsertedAs(100L);
        given(mapper.findById(100L)).willReturn(Optional.of(response(100L, " 11월분 ")));

        ReceiptResponse created = service.create(ACTOR, request(TODAY, "50000", ReceiptMethod.TRANSFER, "  11월분  "));

        ArgumentCaptor<ReceiptInsertParam> param = ArgumentCaptor.forClass(ReceiptInsertParam.class);
        verify(mapper).insert(param.capture());
        assertThat(param.getValue().getCustomerId()).isEqualTo(10L);
        assertThat(param.getValue().getReceiptDate()).isEqualTo(TODAY);
        assertThat(param.getValue().getAmount()).isEqualByComparingTo("50000");
        assertThat(param.getValue().getMethod()).isEqualTo(ReceiptMethod.TRANSFER);
        assertThat(param.getValue().getMemo()).isEqualTo("11월분");
        assertThat(param.getValue().getCreatedAt()).isEqualTo(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        assertThat(param.getValue().getCreatedBy()).isEqualTo(ACTOR);
        assertThat(created.receiptId()).isEqualTo(100L);
    }

    @Test
    @DisplayName("등록: 공백뿐인 메모는 null 로 저장 / 거래중지(INACTIVE) 거래처도 받을 수 있다 (외상 회수 — 결정 4)")
    void createBlankMemoAndInactiveCustomer() {
        givenCustomer(10L, CustomerStatus.INACTIVE);
        givenInsertedAs(101L);
        given(mapper.findById(101L)).willReturn(Optional.of(response(101L, null)));

        service.create(ACTOR, request(TODAY, "1", ReceiptMethod.CASH, "   "));

        ArgumentCaptor<ReceiptInsertParam> param = ArgumentCaptor.forClass(ReceiptInsertParam.class);
        verify(mapper).insert(param.capture());
        assertThat(param.getValue().getMemo()).isNull();
        assertThat(audit(AuditAction.CREATE, 101L)).doesNotContainKey("hasMemo");
    }

    @Test
    @DisplayName("등록 수금일: 1년 전 당일·오늘은 허용, 1년 전 하루 전·내일(미래)은 400 receiptDate — 저장·감사 로그 없음 (결정 3)")
    void receiptDateRange() {
        givenCustomer(10L, CustomerStatus.ACTIVE);
        givenInsertedAs(102L);
        given(mapper.findById(102L)).willReturn(Optional.of(response(102L, null)));

        service.create(ACTOR, request(TODAY.minusYears(1), "1000", ReceiptMethod.CASH, null));

        for (LocalDate bad : new LocalDate[]{TODAY.minusYears(1).minusDays(1), TODAY.plusDays(1)}) {
            assertThatThrownBy(() -> service.create(ACTOR, request(bad, "1000", ReceiptMethod.CASH, null)))
                    .isInstanceOfSatisfying(BusinessException.class, e -> {
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                        assertThat(e.getErrors()).singleElement().satisfies(f -> {
                            assertThat(f.field()).isEqualTo("receiptDate");
                            assertThat(f.reason()).contains("1년 전부터 오늘까지");
                        });
                    });
        }
        verify(mapper).insert(any());
    }

    @Test
    @DisplayName("등록: 없거나 삭제된 거래처는 404 CUSTOMER_NOT_FOUND — 저장·감사 로그 없음")
    void createUnknownCustomer() {
        given(customerQueryService.findForSale(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(ACTOR, new ReceiptCreateRequest(99L, TODAY, new BigDecimal("1000"), ReceiptMethod.CASH, null)))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
        verify(mapper, never()).insert(any());
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 등록: CREATE · RECEIPT(대상 ID = 수금 ID), 거래처 코드·상호, 수금일·금액·방법, 메모는 있음만(내용 없음)")
    void auditCreate() {
        givenCustomer(10L, CustomerStatus.ACTIVE);
        givenInsertedAs(103L);
        given(mapper.findById(103L)).willReturn(Optional.of(response(103L, "국민 123-456 입금")));

        service.create(ACTOR, request(TODAY, "50000", ReceiptMethod.TRANSFER, "국민 123-456 입금"));

        Map<String, Object> detail = audit(AuditAction.CREATE, 103L);
        assertThat(detail.get("target")).isEqualTo(Map.of("customerCode", "C-0010", "salonName", "헤어살롱 봄"));
        assertThat(detail).containsEntry("receiptDate", TODAY)
                .containsEntry("method", ReceiptMethod.TRANSFER)
                .containsEntry("hasMemo", true);
        assertThat((BigDecimal) detail.get("amount")).isEqualByComparingTo("50000");
        assertThat(detail.toString()).doesNotContain("123-456").doesNotContain("국민");
    }

    @Test
    @DisplayName("삭제: 논리 삭제(삭제 시각·삭제자) + 감사 로그 DELETE (지운 수금의 수금일·금액·방법) / 없거나 이미 삭제됨 404 — 감사 로그 없음")
    void delete() {
        given(mapper.findById(100L)).willReturn(Optional.of(response(100L, null)));
        given(mapper.softDelete(100L, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC), ACTOR)).willReturn(1);

        service.delete(ACTOR, 100L);

        verify(mapper).softDelete(100L, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC), ACTOR);
        Map<String, Object> detail = audit(AuditAction.DELETE, 100L);
        assertThat(detail.get("target")).isEqualTo(Map.of("customerCode", "C-0010", "salonName", "헤어살롱 봄"));
        assertThat(detail).containsEntry("receiptDate", TODAY).containsEntry("method", ReceiptMethod.CASH).doesNotContainKey("hasMemo");
        assertThat((BigDecimal) detail.get("amount")).isEqualByComparingTo("50000");

        given(mapper.findById(99L)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(ACTOR, 99L))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RECEIPT_NOT_FOUND);
        verify(mapper, never()).softDelete(eq(99L), any(), anyLong());
    }

    @Test
    @DisplayName("삭제: 확인 뒤 다른 요청이 먼저 지웠으면(0행) 404 — 감사 로그를 남기지 않는다")
    void deleteRace() {
        given(mapper.findById(100L)).willReturn(Optional.of(response(100L, null)));
        given(mapper.softDelete(eq(100L), any(), eq(ACTOR))).willReturn(0);

        assertThatThrownBy(() -> service.delete(ACTOR, 100L))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RECEIPT_NOT_FOUND);
        verifyNoInteractions(auditLogger);
    }

    // ===== 도우미 =====

    private Map<String, Object> audit(AuditAction action, long receiptId) {
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(action), eq(AuditTargetType.RECEIPT), eq(receiptId), detail.capture());
        return detail.getValue().toMap();
    }

    private void givenCustomer(long customerId, CustomerStatus status) {
        given(customerQueryService.findForSale(customerId))
                .willReturn(Optional.of(new CustomerSaleInfo(customerId, "C-0010", "헤어살롱 봄", status)));
    }

    /** Mapper 의 등록이 생성된 ID 를 채우는 것처럼 */
    private void givenInsertedAs(long receiptId) {
        willAnswer(inv -> {
            ((ReceiptInsertParam) inv.getArgument(0)).setReceiptId(receiptId);
            return 1;
        }).given(mapper).insert(any());
    }

    private static ReceiptCreateRequest request(LocalDate date, String amount, ReceiptMethod method, String memo) {
        return new ReceiptCreateRequest(10L, date, new BigDecimal(amount), method, memo);
    }

    private static ReceiptResponse response(long receiptId, String memo) {
        return new ReceiptResponse(receiptId, 10L, "C-0010", "헤어살롱 봄", TODAY, new BigDecimal("50000"), ReceiptMethod.CASH, memo,
                "담당자", OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }
}
