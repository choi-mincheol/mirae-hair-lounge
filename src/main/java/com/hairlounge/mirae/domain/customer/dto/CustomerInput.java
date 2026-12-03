package com.hairlounge.mirae.domain.customer.dto;

/**
 * 거래처 등록·수정 요청이 함께 갖는 입력 항목. (T04-02)
 *
 * <p>등록({@link CustomerCreateRequest})과 수정({@link CustomerUpdateRequest})은 받는 항목이 같다 (코드는 둘 다 받지 않는다).
 * 서비스는 이 인터페이스로 받아 같은 규칙으로 정리한다 — 앞뒤 공백 제거, 빈 값 null, 번호는 숫자만.
 * record 의 접근자가 그대로 이 메서드들을 구현한다.</p>
 */
public interface CustomerInput {

    String salonName();

    String ownerName();

    String ownerPhone();

    String salonTel();

    String businessNo();

    String zipCode();

    String address();

    String addressDetail();

    String region();

    String memo();
}
