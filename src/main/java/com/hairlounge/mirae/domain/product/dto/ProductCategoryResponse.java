package com.hairlounge.mirae.domain.product.dto;

import java.time.OffsetDateTime;

/**
 * 카테고리 응답 — 목록 항목·상세 공통. (F-PRD-01, T03-01)
 *
 * <p>MyBatis 가 조회 결과를 바로 이 record 로 만든다 (생성자 인자명 = 컬럼 별칭).
 * 채번용 내부 값({@code last_product_seq})과 등록자·수정자 ID 는 담지 않는다.</p>
 *
 * @param categoryCode 상품코드 접두어 (등록 후 변경 불가)
 * @param active       사용 여부
 * @param productCount 삭제되지 않은 상품 수 — 화면에서 삭제 가능 여부를 안내하는 용도
 *                     (삭제 가능 판단은 삭제된 상품까지 세는 서비스가 한다)
 */
public record ProductCategoryResponse(long categoryId, String categoryCode, String categoryName, int sortOrder,
                                      boolean active, long productCount,
                                      OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
