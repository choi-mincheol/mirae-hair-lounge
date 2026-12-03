package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.global.util.Masking;

/**
 * 정리를 마친 거래처 입력값 — 수정({@link CustomerMapper#update})에 쓴다. (T04-02)
 *
 * <p>서비스가 요청을 정리한 결과다: 앞뒤 공백 제거, 빈 값 null, 휴대폰·매장 전화·사업자번호는 숫자만.
 * 개인정보 원문을 담으므로 {@link #toString()} 을 마스킹한다 (ISMS L-4).</p>
 */
public record CustomerValues(
        String salonName,
        String ownerName,
        String ownerPhone,
        String salonTel,
        String businessNo,
        String zipCode,
        String address,
        String addressDetail,
        String region,
        String memo) {

    @Override
    public String toString() {
        return "CustomerValues[salonName=" + salonName + ", ownerName=" + Masking.name(ownerName)
                + ", ownerPhone=" + Masking.phone(ownerPhone) + ", region=" + region + "]";
    }
}
