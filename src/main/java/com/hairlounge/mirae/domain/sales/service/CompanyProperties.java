package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.global.util.Masking;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 공급자(우리 회사 — 미래미용마트) 정보 ({@code mirae.company.*}). 거래명세서의 "공급자" 칸에 인쇄한다. (T06-05, F-SAL-06)
 *
 * <p>값은 {@code application.yml} 의 {@code mirae.company.*} 에 <b>평문</b>으로 둔다 — 영수증·명세서에 늘 인쇄되는 공개 사업자 정보이고,
 * 어느 PC 에서 저장소를 받아도 그대로 동작하게 (2026-12-08 사용자 결정, T06-05 보완. 처음엔 mirae.env 였음).
 * 저장소가 공개라 비밀 값은 넣지 않는다. 지금 값은 임의 값(홍길동 등) — 사용자가 실제 값으로 바꾼다.</p>
 * <ul>
 *   <li>{@code name} — 상호</li>
 *   <li>{@code business-no} — 사업자등록번호 (하이픈 있어도 없어도 됨 → 10자리면 123-45-67890 형식으로)</li>
 *   <li>{@code owner-name} — 대표자</li>
 *   <li>{@code address} — 사업장 주소</li>
 *   <li>{@code tel} — 전화 (숫자만 적으면 하이픈을 넣어 보여 준다)</li>
 * </ul>
 * 비어 있는 항목은 null 로 바꿔 두고, 명세서에는 "(설정 필요)" 로 인쇄한다 — 값이 없어도 앱은 정상 기동한다.
 *
 * @param name       상호
 * @param businessNo 사업자등록번호 (표시 형식)
 * @param ownerName  대표자
 * @param address    사업장 주소
 * @param tel        전화 (표시 형식)
 */
@ConfigurationProperties("mirae.company")
public record CompanyProperties(String name, String businessNo, String ownerName, String address, String tel) {

    public CompanyProperties {
        name = clean(name);
        businessNo = formatDigits(clean(businessNo), true);
        ownerName = clean(ownerName);
        address = clean(address);
        tel = formatDigits(clean(tel), false);
    }

    /** 상호·사업자번호가 모두 있으면 설정된 것으로 본다 (명세서 위 "설정 필요" 안내 기준) */
    public boolean isConfigured() {
        return name != null && businessNo != null;
    }

    /** 앞뒤 공백 제거, 비었으면 null */
    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }

    /**
     * 하이픈·공백을 뺀 값이 숫자뿐이면 표시 형식으로 바꾼다 (사업자번호 123-45-67890, 전화 010-1234-5678).
     * 형식에 맞지 않으면 적은 그대로 둔다 (예: 대표번호 1588-0000 은 그대로).
     */
    private static String formatDigits(String value, boolean businessNo) {
        if (value == null) {
            return null;
        }
        String digits = value.replaceAll("[\\s-]", "");
        if (!digits.matches("\\d+")) {
            return value;
        }
        String formatted = businessNo ? Masking.formatBusinessNo(digits) : Masking.formatPhone(digits);
        return formatted.equals(digits) ? value : formatted;
    }
}
