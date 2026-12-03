package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.global.util.Masking;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 거래처 수정 요청 — <b>전체 수정(PUT)</b>. (T04-02, F-CUS-03, docs/menus/M04-customer.md 4장)
 *
 * <p>항목·형식 규칙은 등록({@link CustomerCreateRequest})과 같다. 전체 수정이므로 보내지 않은(또는 빈) 항목은 <b>지워진다</b>
 * — 화면은 상세를 받아 모든 칸을 채운 뒤 보낸다. 거래처 코드·상태는 바꾸지 않는다 (상태는 PATCH, 관리자).</p>
 *
 * <p>대표자명·휴대폰은 개인정보라 {@link #toString()} 에서 마스킹한다 (ISMS L-4).</p>
 */
public record CustomerUpdateRequest(
        @NotBlank(message = "상호를 입력해 주세요.")
        @Size(max = 100, message = "상호는 100자 이하로 입력해 주세요.")
        String salonName,

        @Size(max = 50, message = "대표자명은 50자 이하로 입력해 주세요.")
        String ownerName,

        @Pattern(regexp = CustomerCreateRequest.PHONE, message = "휴대폰 번호 형식이 올바르지 않습니다. (예: 010-1234-5678)")
        String ownerPhone,

        @Pattern(regexp = CustomerCreateRequest.TEL, message = "매장 전화번호 형식이 올바르지 않습니다. (예: 02-123-4567)")
        String salonTel,

        @Pattern(regexp = CustomerCreateRequest.BUSINESS_NO, message = "사업자등록번호는 숫자 10자리로 입력해 주세요. (예: 123-45-67890)")
        String businessNo,

        @Pattern(regexp = CustomerCreateRequest.ZIP_CODE, message = "우편번호는 숫자 5자리로 입력해 주세요.")
        String zipCode,

        @Size(max = 200, message = "주소는 200자 이하로 입력해 주세요.")
        String address,

        @Size(max = 100, message = "상세 주소는 100자 이하로 입력해 주세요.")
        String addressDetail,

        @Size(max = 30, message = "지역은 30자 이하로 입력해 주세요.")
        String region,

        @Size(max = 1000, message = "메모는 1000자 이하로 입력해 주세요.")
        String memo) implements CustomerInput {

    /** 개인정보(대표자명·휴대폰)는 마스킹하고, 주소·메모는 빼고 보여 준다 (ISMS L-4) */
    @Override
    public String toString() {
        return "CustomerUpdateRequest[salonName=" + salonName + ", ownerName=" + Masking.name(ownerName)
                + ", ownerPhone=" + (ownerPhone == null ? null : Masking.phone(ownerPhone.replace("-", "")))
                + ", region=" + region + "]";
    }
}
