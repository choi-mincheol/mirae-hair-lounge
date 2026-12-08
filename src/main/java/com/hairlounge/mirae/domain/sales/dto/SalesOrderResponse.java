package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderDetailRow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 판매 상세 응답 (T06-02 상세 조회 — T06-01 등록·T06-02 수정 결과도 같은 형식).
 *
 * @param orderNo         판매번호 SO-yyyyMMdd-0001 (발급 후 바뀌지 않음 — 수정으로 판매일이 바뀌면 번호의 날짜와 다를 수 있다)
 * @param customerCode    거래처 코드 (C-0001)
 * @param salonName       상호 (개인정보 아님)
 * @param totalAmount     합계 (부가세 포함) = Σ 품목 금액
 * @param supplyAmount    공급가액 = round(합계 / 1.1)
 * @param vatAmount       세액 = 합계 − 공급가액
 * @param createdByName   등록자 이름
 * @param confirmedAt     확정 일시 (확정 전 null)
 * @param canceledAt      취소 일시 (취소 전 null)
 * @param cancelReason    취소 사유
 */
public record SalesOrderResponse(
        long orderId,
        String orderNo,
        SalesOrderStatus status,
        long customerId,
        String customerCode,
        String salonName,
        LocalDate orderDate,
        BigDecimal totalAmount,
        BigDecimal supplyAmount,
        BigDecimal vatAmount,
        String memo,
        OffsetDateTime createdAt,
        String createdByName,
        OffsetDateTime updatedAt,
        OffsetDateTime confirmedAt,
        String confirmedByName,
        OffsetDateTime canceledAt,
        String canceledByName,
        String cancelReason,
        List<SalesOrderItemResponse> items) {

    public SalesOrderResponse {
        items = List.copyOf(items);
    }

    public static SalesOrderResponse of(SalesOrderDetailRow r, List<SalesOrderItemResponse> items) {
        return new SalesOrderResponse(r.orderId(), r.orderNo(), r.status(), r.customerId(), r.customerCode(), r.salonName(),
                r.orderDate(), r.totalAmount(), r.supplyAmount(), r.vatAmount(), r.memo(), r.createdAt(), r.createdByName(),
                r.updatedAt(), r.confirmedAt(), r.confirmedByName(), r.canceledAt(), r.canceledByName(), r.cancelReason(), items);
    }
}
