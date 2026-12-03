package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;

/**
 * 거래처 목록 검색 조건. (T04-01, F-CUS-02 — 값이 null 이면 그 조건 없음)
 *
 * @param keywordPattern LIKE 이스케이프({@code \ % _})를 마친 검색어 — 상호·대표자명·거래처 코드 부분 일치
 * @param region         영업 지역 (앞뒤 공백 지운 값과 정확히 일치)
 * @param status         거래 상태
 */
public record CustomerSearchCondition(String keywordPattern, String region, CustomerStatus status) {
}
