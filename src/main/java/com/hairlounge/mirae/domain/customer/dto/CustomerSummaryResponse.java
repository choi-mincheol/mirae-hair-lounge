package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.global.util.Masking;

/**
 * 거래처 목록 행 응답. (T04-01, F-CUS-02 — 화면: docs/menus/M04-customer.md 1장)
 *
 * <p><b>개인정보는 항상 마스킹</b> (ISMS P-2): 대표자명 {@code 김*희}, 대표자 휴대폰 {@code 010-****-5678}.
 * 매장 전화는 사업장 정보라 하이픈만 넣어 그대로 보낸다. 최근 거래일·이번달 매출은 판매(T06) 이후에 붙인다.</p>
 */
public record CustomerSummaryResponse(
        long customerId,
        String customerCode,
        String salonName,
        String ownerName,
        String ownerPhone,
        String salonTel,
        String region,
        CustomerStatus status) {

    /** 조회 행을 마스킹한 목록 응답으로 바꾼다 */
    public static CustomerSummaryResponse of(CustomerRow row) {
        return new CustomerSummaryResponse(row.customerId(), row.customerCode(), row.salonName(),
                Masking.name(row.ownerName()), Masking.phone(row.ownerPhone()), Masking.formatPhone(row.salonTel()),
                row.region(), row.status());
    }
}
