package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionResponse;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryStock;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionInsertParam;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionMapper;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link InventoryCommandService} 단위 테스트 — 옵션 재고 행 생성, 삭제 전 재고 확인(F-PRD-06) (T05-01),
 * 입고·조정 등록(F-INV-02·03 — 조합 규칙·권한·잠금 순서·재고 부족) (T05-02). Mapper 는 Mock, 고정 시계.
 */
class InventoryCommandServiceTest {

    private static final long ACTOR = 1L;
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);

    private final InventoryMapper mapper = mock(InventoryMapper.class);
    private final InventoryTransactionMapper txnMapper = mock(InventoryTransactionMapper.class);
    private final InventoryCommandService service = new InventoryCommandService(mapper, txnMapper,
            Clock.fixed(T.toInstant(), ZoneOffset.UTC));

    @Test
    @DisplayName("재고 행 생성: 옵션 ID·처리자로 수량 0 행을 만든다")
    void openStock() {
        service.openStock(70L, 1L);

        verify(mapper).insertInitial(70L, 1L);
    }

    @Test
    @DisplayName("재고 확인: 잠근 재고가 모두 0 이면 통과 / 확인할 옵션이 없으면 잠그지도 않는다")
    void noStockPasses() {
        given(mapper.lockBySkuIds(List.of(1L, 2L))).willReturn(List.of(new InventoryStock(1L, "A-01", 0), new InventoryStock(2L, "A-02", 0)));

        assertThatCode(() -> service.ensureNoStock(List.of(1L, 2L))).doesNotThrowAnyException();
        assertThatCode(() -> service.ensureNoStock(List.of())).doesNotThrowAnyException();
        verify(mapper).lockBySkuIds(List.of(1L, 2L));
        verify(mapper, never()).lockBySkuIds(List.of());
    }

    @Test
    @DisplayName("재고 확인: 재고가 남은 옵션이 있으면 409 PRODUCT_HAS_STOCK — 문구에 남은 옵션 코드·수량만 (0개 옵션은 빼고)")
    void stockRemainingRejected() {
        given(mapper.lockBySkuIds(List.of(1L, 2L, 3L))).willReturn(List.of(
                new InventoryStock(1L, "CLR-0001-01", 3), new InventoryStock(2L, "CLR-0001-02", 0), new InventoryStock(3L, "CLR-0001-03", 1)));

        assertThatThrownBy(() -> service.ensureNoStock(List.of(1L, 2L, 3L)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    org.assertj.core.api.Assertions.assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_HAS_STOCK);
                    org.assertj.core.api.Assertions.assertThat(e.getMessage())
                            .contains("CLR-0001-01 3개, CLR-0001-03 1개")
                            .doesNotContain("CLR-0001-02");
                });
    }

    @Test
    @DisplayName("재고 확인: 남은 옵션이 5개를 넘으면 5개만 나열하고 \"외 N개 옵션\" 으로 줄인다")
    void longListShortened() {
        List<InventoryStock> stocks = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (long id = 1; id <= 7; id++) {
            stocks.add(new InventoryStock(id, "S-" + id, 1));
            ids.add(id);
        }
        given(mapper.lockBySkuIds(ids)).willReturn(stocks);

        assertThatThrownBy(() -> service.ensureNoStock(ids))
                .isInstanceOfSatisfying(BusinessException.class, e -> org.assertj.core.api.Assertions.assertThat(e.getMessage())
                        .contains("S-5 1개 외 2개 옵션")
                        .doesNotContain("S-6"));
        verify(mapper, never()).insertInitial(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
    }

    // ===== 입고 · 조정 등록 (T05-02) =====

    @Test
    @DisplayName("입고: 재고 행 잠금 → (다음 문장) 삭제 여부 확인 → 현재고 + 수량·최근 입고 일시 갱신 → 이력(MANUAL, 매입처·메모 공백 정리) 순서, 결과에 변동 후 재고 (시나리오 1)")
    void inbound() {
        stock(22L, 5);
        willAnswer(inv -> {
            inv.<InventoryTransactionInsertParam>getArgument(0).setTxnId(900L);
            return 1;
        }).given(txnMapper).insert(any());

        InventoryTransactionResponse result = service.record(ACTOR, false,
                new InventoryTransactionRequest(22L, InventoryTxnType.INBOUND, 20, null, "  OO상사 ", " "));

        InOrder order = inOrder(mapper, txnMapper);
        order.verify(mapper).lockQuantity(22L);
        order.verify(mapper).isActiveSku(22L);
        order.verify(mapper).updateQuantity(22L, 25, true, T, ACTOR);
        order.verify(txnMapper).insert(any());
        InventoryTransactionInsertParam txn = capturedTxn();
        assertThat(txn.getTxnType()).isEqualTo(InventoryTxnType.INBOUND);
        assertThat(txn.getQuantity()).isEqualTo(20);
        assertThat(txn.getQuantityAfter()).isEqualTo(25);
        assertThat(txn.getRefType()).isEqualTo(InventoryRefType.MANUAL);
        assertThat(txn.getRefId()).isNull();
        assertThat(txn.getReasonCode()).isNull();
        assertThat(txn.getSupplierName()).isEqualTo("OO상사");
        assertThat(txn.getMemo()).isNull();
        assertThat(txn.getCreatedAt()).isEqualTo(T);
        assertThat(txn.getCreatedBy()).isEqualTo(ACTOR);
        assertThat(result).isEqualTo(new InventoryTransactionResponse(900L, 22L, InventoryTxnType.INBOUND, 20, 25));
    }

    @Test
    @DisplayName("관리자 조정: 증가는 더하고 감소는 뺀다, 최근 입고 일시는 바꾸지 않는다(inbound=false), 사유가 이력에 남는다 / 현재고와 같은 양 감소 → 0")
    void adminAdjusts() {
        stock(22L, 5);
        // MyBatis 가 생성 키를 채우는 동작을 흉내 낸다 (Mock 은 채우지 않음 → S-031)
        willAnswer(inv -> {
            inv.<InventoryTransactionInsertParam>getArgument(0).setTxnId(901L);
            return 1;
        }).given(txnMapper).insert(any());

        assertThat(service.record(ACTOR, true, adjust(InventoryTxnType.ADJUST_IN, 3, InventoryReasonCode.STOCKTAKE)).quantityAfter()).isEqualTo(8);
        assertThat(service.record(ACTOR, true, adjust(InventoryTxnType.ADJUST_OUT, 5, InventoryReasonCode.DAMAGED)).quantityAfter()).isZero();

        verify(mapper).updateQuantity(22L, 8, false, T, ACTOR);
        verify(mapper).updateQuantity(22L, 0, false, T, ACTOR);
        ArgumentCaptor<InventoryTransactionInsertParam> captor = ArgumentCaptor.forClass(InventoryTransactionInsertParam.class);
        verify(txnMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(InventoryTransactionInsertParam::getReasonCode)
                .containsExactly(InventoryReasonCode.STOCKTAKE, InventoryReasonCode.DAMAGED);
    }

    @Test
    @DisplayName("현재고보다 큰 감소 → 409 INSUFFICIENT_STOCK(문구에 현재고), 재고·이력 그대로 (시나리오 3)")
    void insufficientStock() {
        stock(22L, 3);

        assertThatThrownBy(() -> service.record(ACTOR, true, adjust(InventoryTxnType.ADJUST_OUT, 4, InventoryReasonCode.LOST)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
                    assertThat(e.getMessage()).contains("현재고(3개)");
                });
        verify(mapper, never()).updateQuantity(anyLong(), anyInt(), anyBoolean(), any(), anyLong());
        verifyNoInteractions(txnMapper);
    }

    @Test
    @DisplayName("일반 사용자의 조정 → 403 ACCESS_DENIED, 잠그지도 않는다 (컨트롤러가 먼저 막지만 서비스도 이중 방어, 시나리오 2)")
    void userCannotAdjust() {
        assertThatThrownBy(() -> service.record(ACTOR, false, adjust(InventoryTxnType.ADJUST_OUT, 1, InventoryReasonCode.DAMAGED)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCESS_DENIED));
        assertThatThrownBy(() -> service.record(ACTOR, false, adjust(InventoryTxnType.ADJUST_IN, 1, InventoryReasonCode.ETC)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCESS_DENIED));
        verifyNoInteractions(mapper, txnMapper);
    }

    @Test
    @DisplayName("조합 규칙 400 (잠그기 전): 판매 출고·취소 직접 등록(시나리오 4) / 조정 사유 없음 / 조정에 매입처 / 입고에 사유")
    void combinationRules() {
        expectInvalid(new InventoryTransactionRequest(22L, InventoryTxnType.SALE_OUT, 1, null, null, null), "txnType");
        expectInvalid(new InventoryTransactionRequest(22L, InventoryTxnType.SALE_CANCEL_IN, 1, null, null, null), "txnType");
        expectInvalid(new InventoryTransactionRequest(22L, InventoryTxnType.ADJUST_OUT, 1, null, null, null), "reasonCode");
        expectInvalid(new InventoryTransactionRequest(22L, InventoryTxnType.ADJUST_IN, 1, InventoryReasonCode.ETC, "OO상사", null), "supplierName");
        expectInvalid(new InventoryTransactionRequest(22L, InventoryTxnType.INBOUND, 1, InventoryReasonCode.ETC, null, null), "reasonCode");
        verifyNoInteractions(mapper, txnMapper);
    }

    @Test
    @DisplayName("옵션 없음 404 PRODUCT_SKU_NOT_FOUND: 재고 행 없음 / 잠근 뒤 확인하니 옵션·상품이 삭제됨 — 재고·이력 그대로")
    void missingOrDeletedSku() {
        given(mapper.lockQuantity(98L)).willReturn(Optional.empty());
        given(mapper.lockQuantity(99L)).willReturn(Optional.of(4));
        given(mapper.isActiveSku(99L)).willReturn(false);

        expectCode(() -> service.record(ACTOR, false, inbound(98L, 1)), ErrorCode.PRODUCT_SKU_NOT_FOUND);
        expectCode(() -> service.record(ACTOR, false, inbound(99L, 1)), ErrorCode.PRODUCT_SKU_NOT_FOUND);
        verify(mapper, never()).updateQuantity(anyLong(), anyInt(), anyBoolean(), any(), anyLong());
        verifyNoInteractions(txnMapper);
    }

    private void stock(long skuId, int quantity) {
        given(mapper.lockQuantity(skuId)).willReturn(Optional.of(quantity));
        given(mapper.isActiveSku(skuId)).willReturn(true);
    }

    private static InventoryTransactionRequest adjust(InventoryTxnType type, int quantity, InventoryReasonCode reason) {
        return new InventoryTransactionRequest(22L, type, quantity, reason, null, null);
    }

    private static InventoryTransactionRequest inbound(long skuId, int quantity) {
        return new InventoryTransactionRequest(skuId, InventoryTxnType.INBOUND, quantity, null, null, null);
    }

    private InventoryTransactionInsertParam capturedTxn() {
        ArgumentCaptor<InventoryTransactionInsertParam> captor = ArgumentCaptor.forClass(InventoryTransactionInsertParam.class);
        verify(txnMapper).insert(captor.capture());
        return captor.getValue();
    }

    private void expectInvalid(InventoryTransactionRequest request, String field) {
        assertThatThrownBy(() -> service.record(ACTOR, true, request))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly(field);
                });
    }

    private static void expectCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
