package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.global.util.Masking;

/**
 * 거래명세서의 "공급받는자" 칸 (T06-05, F-SAL-06). 판매 도메인이 거래처 Mapper 를 직접 쓰지 않도록 거래처 서비스가 만든다.
 *
 * <p>명세서는 그 거래처에 실제로 전달하는 문서라 <b>대표자명은 원문</b>이다 (2026-12-08 사용자 결정 — 조회 사실은 서비스가 기록).
 * 연락처는 매장 전화만 담고 대표자 휴대폰은 담지 않는다. 로그에 찍혀도 대표자명 원문이 남지 않게 {@link #toString()} 을 마스킹한다 (ISMS L-4).</p>
 *
 * @param customerCode 거래처 코드
 * @param salonName    상호
 * @param businessNo   사업자등록번호 (123-45-67890 형식, 없으면 null)
 * @param ownerName    대표자명 (원문)
 * @param address      주소 (기본 주소 + 상세 주소, 없으면 null)
 * @param salonTel     매장 전화 (하이픈 형식, 없으면 null)
 */
public record CustomerStatementInfo(
        String customerCode,
        String salonName,
        String businessNo,
        String ownerName,
        String address,
        String salonTel) {

    @Override
    public String toString() {
        return "CustomerStatementInfo[customerCode=" + customerCode + ", salonName=" + salonName
                + ", ownerName=" + Masking.name(ownerName) + "]";
    }
}
