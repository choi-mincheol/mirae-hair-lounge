package com.hairlounge.mirae.global.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link Texts} 단위 테스트. (T10-04 — 선택 입력 칸 정리 공통 부품)
 */
class TextsTest {

    @Test
    @DisplayName("blankToNull: null·빈 글자·공백·탭·줄바꿈·전각 공백뿐이면 null (값 없음)")
    void blankIsNull() {
        assertThat(Texts.blankToNull(null)).isNull();
        assertThat(Texts.blankToNull("")).isNull();
        assertThat(Texts.blankToNull("   ")).isNull();
        assertThat(Texts.blankToNull("\t\n ")).isNull();
        assertThat(Texts.blankToNull("　　")).isNull();
    }

    @Test
    @DisplayName("blankToNull: 앞뒤 공백(전각 공백 포함)을 지우고 가운데 공백은 그대로 — 2026-12-17 strip 으로 통일")
    void stripsBothEnds() {
        assertThat(Texts.blankToNull("  강남 1구역 ")).isEqualTo("강남 1구역");
        assertThat(Texts.blankToNull("　홍 길동　")).isEqualTo("홍 길동");
        assertThat(Texts.blankToNull("\t메모\n")).isEqualTo("메모");
        assertThat(Texts.blankToNull("그대로")).isEqualTo("그대로");
    }
}
