package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;

import java.math.BigDecimal;

/**
 * 상품 목록 CSV 한 줄 = 옵션 하나 (T09-04b — {@code ProductMapper#exportRows}). 옵션이 없는 상품은 옵션 칸이 빈 한 줄.
 * 상품 메모는 넣지 않는다 (자유 입력). 매입가는 서비스가 관리자에게만 칸을 만든다.
 *
 * @param optionName 옵션명 — null 이면 기본 옵션
 */
public record ProductExportRow(String categoryName, String productCode, String productName, String brand, String spec,
                               ProductUnit unit, String skuCode, String optionName, SkuStatus skuStatus, BigDecimal salePrice,
                               BigDecimal purchasePrice, Integer safetyStock) {

    /** 매입가가 들어 있어 기본 toString 이 로그에 원가를 남기지 않게 — 코드만 */
    @Override
    public String toString() {
        return "ProductExportRow[productCode=" + productCode + ", skuCode=" + skuCode + "]";
    }
}
