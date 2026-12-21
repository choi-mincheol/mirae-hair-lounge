package com.hairlounge.mirae.global.util;

/**
 * 입력 글자 정리 도우미. (T10-04 — 서비스 7곳의 {@code blankToNull} 사본과 거래처 지역 검색 2곳을 모음)
 *
 * <p>앞뒤 공백 제거는 {@link String#strip()} — 일반 공백·탭·줄바꿈뿐 아니라 한글 입력기로 들어갈 수 있는
 * <b>전각 공백(U+3000)</b> 도 지운다. "비었는지" 판단({@link String#isBlank()})과 같은 기준이다
 * (2026-12-17 사용자 결정 — 이전 사본 5곳은 {@code trim()} 이라 전각 공백을 남겼다).</p>
 *
 * <p>서비스에 {@code blankToNull} 을 다시 만들지 않는다 — {@code ServerCommonPartsGuardTest} 가 검사.</p>
 */
public final class Texts {

    private Texts() {
    }

    /**
     * 선택 입력 칸의 값 정리: null·빈 글자·공백뿐이면 null(값 없음/조건 없음), 아니면 앞뒤 공백을 지운 값.
     * 가운데 공백은 그대로 둔다 (예: {@code "  홍 길동　"} → {@code "홍 길동"}).
     */
    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
