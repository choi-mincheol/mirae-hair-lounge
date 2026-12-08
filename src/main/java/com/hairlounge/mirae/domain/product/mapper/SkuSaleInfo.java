package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;

import java.math.BigDecimal;

/**
 * 판매 등록에 필요한 옵션 정보 (T06-01 — 판매 품목 스냅샷·기본 단가·판매 가능 여부).
 * 삭제되지 않은 옵션이면서 상품도 삭제되지 않은 것만 조회된다 ({@code ProductSkuMapper#findSaleInfoByIds}).
 *
 * @param skuId       옵션 ID
 * @param skuCode     옵션 코드 (스냅샷)
 * @param productName 상품명 (스냅샷)
 * @param optionName  옵션명 (기본 옵션이면 null, 스냅샷)
 * @param spec        규격 (상품 공통, 스냅샷)
 * @param unit        단위 (상품 공통, 스냅샷)
 * @param salePrice   옵션 판매가 — 단가를 비우면 이 값 (부가세 포함)
 * @param status      판매 상태 — STOPPED 면 판매 등록 불가
 */
public record SkuSaleInfo(
        long skuId,
        String skuCode,
        String productName,
        String optionName,
        String spec,
        ProductUnit unit,
        BigDecimal salePrice,
        SkuStatus status) {
}
