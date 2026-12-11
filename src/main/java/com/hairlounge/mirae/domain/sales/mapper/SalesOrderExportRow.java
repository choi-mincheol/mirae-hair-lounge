package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 판매 목록 CSV 한 줄 (T09-04 — {@code SalesOrderMapper#exportRows}). 판매 1건 = 1줄, 메모는 넣지 않는다 (개인정보가 섞일 수 있음).
 *
 * @param businessNo 거래처 사업자번호 (숫자만 — 서비스가 하이픈을 붙인다, 없으면 null)
 */
public record SalesOrderExportRow(LocalDate orderDate, String orderNo, SalesOrderStatus status, String customerCode,
                                  String salonName, String businessNo, int itemCount, BigDecimal supplyAmount,
                                  BigDecimal vatAmount, BigDecimal totalAmount, OffsetDateTime confirmedAt,
                                  OffsetDateTime canceledAt) {
}
