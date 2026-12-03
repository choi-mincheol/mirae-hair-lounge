package com.hairlounge.mirae.domain.product.mapper;

import java.math.BigDecimal;

/**
 * 옵션 등록 파라미터. ({@link ProductSkuMapper#insert}, T03-02)
 *
 * <p>일반 클래스인 이유: 옵션 추가 API(201 + Location)에 쓸 생성된 옵션 ID 를 MyBatis 가 {@link #setSkuId} 로 채운다.
 * 판매 상태(ON_SALE)·일시는 DB 기본값.</p>
 */
public class ProductSkuInsertParam {

    private final long productId;
    private final String skuCode;
    private final String optionName;
    private final BigDecimal purchasePrice;
    private final BigDecimal salePrice;
    private final int safetyStock;
    private final int sortOrder;
    private final long createdBy;

    /** 등록 후 MyBatis 가 채우는 옵션 ID */
    private Long skuId;

    /**
     * @param skuCode    확정된 옵션 코드
     * @param optionName 공백 정리 후 옵션명 (null = 기본 옵션)
     */
    public ProductSkuInsertParam(long productId, String skuCode, String optionName, BigDecimal purchasePrice,
                                 BigDecimal salePrice, int safetyStock, int sortOrder, long createdBy) {
        this.productId = productId;
        this.skuCode = skuCode;
        this.optionName = optionName;
        this.purchasePrice = purchasePrice;
        this.salePrice = salePrice;
        this.safetyStock = safetyStock;
        this.sortOrder = sortOrder;
        this.createdBy = createdBy;
    }

    public long getProductId() {
        return productId;
    }

    public String getSkuCode() {
        return skuCode;
    }

    public String getOptionName() {
        return optionName;
    }

    public BigDecimal getPurchasePrice() {
        return purchasePrice;
    }

    public BigDecimal getSalePrice() {
        return salePrice;
    }

    public int getSafetyStock() {
        return safetyStock;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public Long getSkuId() {
        return skuId;
    }

    public void setSkuId(Long skuId) {
        this.skuId = skuId;
    }
}
