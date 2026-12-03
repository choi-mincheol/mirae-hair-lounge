package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;

/**
 * 상품 등록 파라미터. ({@link ProductMapper#insert}, T03-02)
 *
 * <p>record 가 아닌 일반 클래스인 이유: 등록 후 DB 가 만든 상품 ID(IDENTITY)를 MyBatis 가 {@link #setProductId} 로
 * 채워 넣어야 하기 때문이다 (useGeneratedKeys — 본보기 {@code UserInsertParam}). 나머지 값은 생성자에서만 받는다.</p>
 */
public class ProductInsertParam {

    private final String productCode;
    private final long categoryId;
    private final String productName;
    private final String brand;
    private final String spec;
    private final ProductUnit unit;
    private final String memo;
    private final int lastSkuSeq;
    private final long createdBy;

    /** 등록 후 MyBatis 가 채우는 상품 ID */
    private Long productId;

    /**
     * @param productCode 확정된 상품코드 (직접 입력 또는 자동 채번)
     * @param brand       공백 정리 후 값 (비었으면 null) — spec·memo 도 같다
     * @param lastSkuSeq  등록과 함께 채번한 옵션 코드 마지막 순번 (다음 옵션 추가 때 이어서 쓴다)
     * @param createdBy   등록자 user_id
     */
    public ProductInsertParam(String productCode, long categoryId, String productName, String brand, String spec,
                              ProductUnit unit, String memo, int lastSkuSeq, long createdBy) {
        this.productCode = productCode;
        this.categoryId = categoryId;
        this.productName = productName;
        this.brand = brand;
        this.spec = spec;
        this.unit = unit;
        this.memo = memo;
        this.lastSkuSeq = lastSkuSeq;
        this.createdBy = createdBy;
    }

    public String getProductCode() {
        return productCode;
    }

    public long getCategoryId() {
        return categoryId;
    }

    public String getProductName() {
        return productName;
    }

    public String getBrand() {
        return brand;
    }

    public String getSpec() {
        return spec;
    }

    public ProductUnit getUnit() {
        return unit;
    }

    public String getMemo() {
        return memo;
    }

    public int getLastSkuSeq() {
        return lastSkuSeq;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public Long getProductId() {
        return productId;
    }

    public void setProductId(Long productId) {
        this.productId = productId;
    }
}
