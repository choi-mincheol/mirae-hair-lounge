package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.global.util.Masking;

import java.time.OffsetDateTime;

/**
 * 거래처 조회 행 (DB 값 그대로 — 전화·사업자번호는 숫자만). (T04-01)
 *
 * <p>대표자명·휴대폰 <b>원문</b>을 담으므로 응답으로 그대로 내보내지 않는다 — 서비스가 마스킹한 응답 record 로 바꾼다.
 * 로그에 찍혀도 원문이 남지 않게 {@link #toString()} 을 마스킹한다 (ISMS L-4). 삭제 정보·등록자는 담지 않는다.</p>
 */
public record CustomerRow(
        long customerId,
        String customerCode,
        String salonName,
        String ownerName,
        String ownerPhone,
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

    /** 개인정보(대표자명·휴대폰)는 마스킹하고, 주소·메모는 빼고 보여 준다 */
    @Override
    public String toString() {
        return "CustomerRow[customerId=" + customerId + ", customerCode=" + customerCode + ", salonName=" + salonName
                + ", ownerName=" + Masking.name(ownerName) + ", ownerPhone=" + Masking.phone(ownerPhone)
                + ", region=" + region + ", status=" + status + "]";
    }
}
