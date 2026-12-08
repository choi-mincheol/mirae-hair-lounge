package com.hairlounge.mirae.domain.inventory.dto;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 재고 현황 한 줄 = 옵션 하나의 재고 (T05-01, F-INV-01). Mapper 가 바로 매핑한다.
 *
 * <p>매입가는 담지 않는다 — 로그인 사용자 누구나 보는 응답이다 (재고 금액은 T05-04 에서 관리자 전용으로).
 * 판매가는 담는다 — 상품 화면에서 누구나 보는 값이고, 판매 등록 화면의 옵션 자동완성(T06-04)이 현재고와 함께 쓴다.</p>
 *
 * @param skuId         옵션 ID
 * @param skuCode       옵션 코드 (기본 옵션은 상품코드와 같음)
 * @param productId     상품 ID
 * @param productCode   상품코드
 * @param productName   상품명
 * @param optionName    옵션명 (기본 옵션이면 null)
 * @param categoryId    카테고리 ID
 * @param categoryName  카테고리명
 * @param unit          단위
 * @param quantity      현재고
 * @param safetyStock   안전재고
 * @param belowSafety   현재고가 안전재고보다 적은가 (화면 강조·미달 필터 기준)
 * @param lastInboundAt 최근 입고 일시 (없으면 null)
 * @param skuStatus     옵션 판매 상태 (판매중지 옵션도 현황에 나온다)
 * @param salePrice     옵션 판매가 (부가세 포함, T06-04)
 */
public record InventoryResponse(
        long skuId,
        String skuCode,
        long productId,
        String productCode,
        String productName,
        String optionName,
        long categoryId,
        String categoryName,
        ProductUnit unit,
        int quantity,
        int safetyStock,
        boolean belowSafety,
        OffsetDateTime lastInboundAt,
        SkuStatus skuStatus,
        BigDecimal salePrice) {
}
