package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;

/**
 * 상품 목록 검색 조건. (T03-02, F-PRD-03 — 값이 null 이면 그 조건 없음)
 *
 * @param keywordPattern LIKE 이스케이프({@code \ % _})를 마친 검색어 — 상품명·상품코드·브랜드·옵션명·옵션 코드 부분 일치
 * @param categoryId     카테고리
 * @param status         ON_SALE = 판매중 옵션이 하나라도 있는 상품, STOPPED = 모든 옵션이 중지된 상품
 */
public record ProductSearchCondition(String keywordPattern, Long categoryId, SkuStatus status) {
}
