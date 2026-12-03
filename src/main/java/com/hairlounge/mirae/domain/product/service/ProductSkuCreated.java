package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.dto.ProductResponse;

/**
 * 옵션 추가 결과 — 새 옵션 ID(Location 헤더용)와 갱신된 상품 상세(응답 본문, 화면 갱신용). (T03-03)
 */
public record ProductSkuCreated(long skuId, ProductResponse product) {
}
