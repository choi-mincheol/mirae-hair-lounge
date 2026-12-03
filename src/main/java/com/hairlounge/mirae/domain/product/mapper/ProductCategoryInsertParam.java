package com.hairlounge.mirae.domain.product.mapper;

/**
 * 카테고리 등록 파라미터. ({@link ProductCategoryMapper#insert}, T03-01)
 *
 * <p>record 가 아닌 일반 클래스인 이유: 등록 후 DB 가 만든 카테고리 ID(IDENTITY)를 MyBatis 가
 * {@link #setCategoryId} 로 다시 채워 넣어야 하기 때문이다 (useGeneratedKeys — 본보기 {@code UserInsertParam}).
 * 나머지 값은 생성자에서만 받아 바뀌지 않게 한다. 사용 여부(TRUE)·채번 번호(0)·일시는 DB 기본값을 쓴다.</p>
 */
public class ProductCategoryInsertParam {

    private final String categoryCode;
    private final String categoryName;
    private final int sortOrder;
    private final Long createdBy;

    /** 등록 후 MyBatis 가 채우는 카테고리 ID */
    private Long categoryId;

    /**
     * @param categoryCode 카테고리 코드 (형식 검증은 요청 검증·DB CHECK 제약)
     * @param categoryName 앞뒤 공백을 제거한 카테고리명
     * @param sortOrder    정렬 순서
     * @param createdBy    등록자 user_id
     */
    public ProductCategoryInsertParam(String categoryCode, String categoryName, int sortOrder, Long createdBy) {
        this.categoryCode = categoryCode;
        this.categoryName = categoryName;
        this.sortOrder = sortOrder;
        this.createdBy = createdBy;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }
}
