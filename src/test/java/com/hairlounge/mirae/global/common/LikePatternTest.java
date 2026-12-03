package com.hairlounge.mirae.global.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LikePattern} 단위 테스트. (T03-02 — 검색어 LIKE 이스케이프 공통 부품)
 */
class LikePatternTest {

    @Test
    @DisplayName("\\ % _ 를 이스케이프하고 앞뒤 공백을 지운다 — 와일드카드가 아니라 글자 그대로 찾게")
    void escape() {
        assertThat(LikePattern.escape("  50%_a\\b ")).isEqualTo("50\\%\\_a\\\\b");
        assertThat(LikePattern.escape("7N")).isEqualTo("7N");
    }

    @Test
    @DisplayName("null·빈 문자열·공백뿐이면 null (검색 조건 없음)")
    void blankIsNull() {
        assertThat(LikePattern.escape(null)).isNull();
        assertThat(LikePattern.escape("")).isNull();
        assertThat(LikePattern.escape("   ")).isNull();
    }
}
