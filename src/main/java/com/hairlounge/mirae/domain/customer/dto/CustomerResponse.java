package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.global.util.Masking;

import java.time.OffsetDateTime;

/**
 * 거래처 상세 응답. (T04-01, F-CUS-03 — docs/menus/M04-customer.md 4장)
 *
 * <p><b>대표자 휴대폰은 기본 마스킹</b>({@code 010-****-5678}), 원문 조회({@code ?unmask=true})일 때만 {@code 010-1234-5678}.
 * 대표자명은 상세에서는 원문이다 (목록에서만 마스킹). 매장 전화·사업자번호는 사업장 정보라 하이픈만 넣어 보낸다.</p>
 *
 * @param ownerPhone       대표자 휴대폰 — {@code ownerPhoneMasked} 가 true 면 마스킹된 값
 * @param ownerPhoneMasked 휴대폰이 마스킹되어 있는가 (화면의 [보기] 버튼 표시용 — 번호가 없으면 false)
 */
public record CustomerResponse(
        long customerId,
        String customerCode,
        String salonName,
        String ownerName,
        String ownerPhone,
        boolean ownerPhoneMasked,
        String salonTel,
        String businessNo,
        String zipCode,
        String address,
        String addressDetail,
        String region,
        CustomerStatus status,
        String memo,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    /**
     * 조회 행을 상세 응답으로 바꾼다.
     *
     * @param unmask true 면 휴대폰 원문(하이픈 표시), false 면 마스킹
     */
    public static CustomerResponse of(CustomerRow row, boolean unmask) {
        boolean masked = !unmask && row.ownerPhone() != null;
        return new CustomerResponse(row.customerId(), row.customerCode(), row.salonName(), row.ownerName(),
                masked ? Masking.phone(row.ownerPhone()) : Masking.formatPhone(row.ownerPhone()), masked,
                Masking.formatPhone(row.salonTel()), Masking.formatBusinessNo(row.businessNo()), row.zipCode(),
                row.address(), row.addressDetail(), row.region(), row.status(), row.memo(), row.createdAt(), row.updatedAt());
    }

    /** 원문 조회 응답이 로그에 찍혀도 개인정보가 남지 않게 마스킹한다 (ISMS L-4) */
    @Override
    public String toString() {
        return "CustomerResponse[customerId=" + customerId + ", customerCode=" + customerCode + ", salonName=" + salonName
                + ", ownerName=" + Masking.name(ownerName)
                + ", ownerPhone=" + (ownerPhone == null ? null : Masking.phone(ownerPhone.replace("-", "")))
                + ", status=" + status + "]";
    }
}
