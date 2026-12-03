package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.global.util.Masking;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 거래처 등록 요청. (T04-01, F-CUS-01, docs/menus/M04-customer.md 3장 — 개인정보 최소 수집 ISMS P-1)
 *
 * <p>상호만 필수. 전화·사업자번호는 하이픈을 넣어도 빼도 된다 — 서비스가 숫자만 남겨 저장한다.
 * 빈 문자열은 "입력 안 함"(null)으로 본다 (그래서 형식 정규식은 빈 값도 허용한다). 앞뒤 공백 제거도 서비스에서 한다.</p>
 *
 * <p>대표자명·휴대폰은 개인정보라 {@link #toString()} 에서 마스킹한다 (ISMS L-4 — 요청이 로그에 찍혀도 원문이 남지 않게).</p>
 *
 * @param ownerPhone 대표자 휴대폰 — {@code 010-1234-5678} 또는 {@code 01012345678}
 * @param salonTel   매장 전화 — 0 으로 시작, 숫자 9~11자리 ({@code 02-123-4567}, {@code 031-1234-5678})
 * @param businessNo 사업자등록번호 — {@code 123-45-67890} 또는 숫자 10자리 (형식만 검사)
 */
public record CustomerCreateRequest(
        @NotBlank(message = "상호를 입력해 주세요.")
        @Size(max = 100, message = "상호는 100자 이하로 입력해 주세요.")
        String salonName,

        @Size(max = 50, message = "대표자명은 50자 이하로 입력해 주세요.")
        String ownerName,

        @Pattern(regexp = PHONE, message = "휴대폰 번호 형식이 올바르지 않습니다. (예: 010-1234-5678)")
        String ownerPhone,

        @Pattern(regexp = TEL, message = "매장 전화번호 형식이 올바르지 않습니다. (예: 02-123-4567)")
        String salonTel,

        @Pattern(regexp = BUSINESS_NO, message = "사업자등록번호는 숫자 10자리로 입력해 주세요. (예: 123-45-67890)")
        String businessNo,

        @Pattern(regexp = ZIP_CODE, message = "우편번호는 숫자 5자리로 입력해 주세요.")
        String zipCode,

        @Size(max = 200, message = "주소는 200자 이하로 입력해 주세요.")
        String address,

        @Size(max = 100, message = "상세 주소는 100자 이하로 입력해 주세요.")
        String addressDetail,

        @Size(max = 30, message = "지역은 30자 이하로 입력해 주세요.")
        String region,

        @Size(max = 1000, message = "메모는 1000자 이하로 입력해 주세요.")
        String memo) implements CustomerInput {

    /** 휴대폰: 01X-XXX(X)-XXXX (하이픈 선택) — 저장 형식 {@code ^01[0-9]{8,9}$} */
    static final String PHONE = "^$|^01[0-9]-?[0-9]{3,4}-?[0-9]{4}$";

    /**
     * 매장 전화: 0 + 지역번호 나머지 1~3자리 - 국번 3~4자리 - 4자리 (하이픈 선택).
     * 앞의 전방 탐색은 숫자 개수를 9~11개로 제한한다 — 저장 형식 {@code ^0[0-9]{8,10}$} 과 맞춤
     */
    static final String TEL = "^$|^(?=(?:-?[0-9]){9,11}$)0[0-9]{1,3}-?[0-9]{3,4}-?[0-9]{4}$";

    /** 사업자번호: XXX-XX-XXXXX (하이픈 선택) — 저장 형식 숫자 10자리 */
    static final String BUSINESS_NO = "^$|^[0-9]{3}-?[0-9]{2}-?[0-9]{5}$";

    /** 우편번호: 숫자 5자리 */
    static final String ZIP_CODE = "^$|^[0-9]{5}$";

    /** 개인정보(대표자명·휴대폰)는 마스킹하고, 주소·메모는 빼고 보여 준다 (ISMS L-4) */
    @Override
    public String toString() {
        return "CustomerCreateRequest[salonName=" + salonName + ", ownerName=" + Masking.name(ownerName)
                + ", ownerPhone=" + (ownerPhone == null ? null : Masking.phone(ownerPhone.replace("-", "")))
                + ", region=" + region + "]";
    }
}
