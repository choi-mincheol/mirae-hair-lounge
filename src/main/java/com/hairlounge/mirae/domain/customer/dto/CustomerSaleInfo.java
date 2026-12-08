package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;

/**
 * 판매 등록에 필요한 거래처 정보 (T06-01). 개인정보(대표자명·연락처·주소)는 담지 않는다.
 *
 * @param customerId   거래처 ID
 * @param customerCode 거래처 코드 (C-0001)
 * @param salonName    상호
 * @param status       거래 상태 — INACTIVE(비활성)면 판매 등록 불가
 */
public record CustomerSaleInfo(long customerId, String customerCode, String salonName, CustomerStatus status) {
}
