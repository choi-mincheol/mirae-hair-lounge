package com.hairlounge.mirae.global.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link Masking} 테스트 — 이름·전화번호 마스킹과 번호 표시 형식. (T04-01, ISMS P-2·L-4)
 */
class MaskingTest {

    @ParameterizedTest(name = "\"{0}\" → \"{1}\"")
    @CsvSource({
            "김철희, 김*희",
            "남궁민수, 남**수",
            "김희, 김*",
            "김, *",
            "' 이영희 ', 이*희",
            "Kim Minsu, K*******u"})
    @DisplayName("이름: 첫 글자와(3자 이상이면) 마지막 글자만 남기고 가운데를 가린다, 한 글자는 통째로 가린다")
    void name(String input, String expected) {
        assertThat(Masking.name(input)).isEqualTo(expected);
    }

    @Test
    @DisplayName("이름: null·공백뿐이면 null")
    void nameBlank() {
        assertThat(Masking.name(null)).isNull();
        assertThat(Masking.name("   ")).isNull();
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "01012345678, 010-****-5678",
            "0161234567, 016-***-4567",
            "0212345678, 02-****-5678",
            "021234567, 02-***-4567",
            "0311234567, 031-***-4567",
            "03112345678, 031-****-5678"})
    @DisplayName("전화번호 마스킹: 가운데 국번을 같은 자릿수의 * 로 (02 는 앞 2자리, 그 밖은 앞 3자리)")
    void phone(String digits, String expected) {
        assertThat(Masking.phone(digits)).isEqualTo(expected);
    }

    @Test
    @DisplayName("전화번호 마스킹: 형식을 모르는 값은 원문이 새지 않게 마지막 4자리만 남기고 가린다, null 은 null")
    void phoneUnknownFormat() {
        assertThat(Masking.phone("010-1234-5678")).isEqualTo("*********5678");
        assertThat(Masking.phone("1234")).isEqualTo("****");
        assertThat(Masking.phone("12345678")).isEqualTo("****5678");
        assertThat(Masking.phone(null)).isNull();
    }

    @Test
    @DisplayName("전화번호 표시: 마스킹 없이 하이픈만 넣는다, 형식이 다르면 그대로")
    void formatPhone() {
        assertThat(Masking.formatPhone("01012345678")).isEqualTo("010-1234-5678");
        assertThat(Masking.formatPhone("021234567")).isEqualTo("02-123-4567");
        assertThat(Masking.formatPhone("0311234567")).isEqualTo("031-123-4567");
        assertThat(Masking.formatPhone("abc")).isEqualTo("abc");
        assertThat(Masking.formatPhone(null)).isNull();
    }

    @Test
    @DisplayName("사업자번호 표시: 123-45-67890, 10자리 숫자가 아니면 그대로")
    void formatBusinessNo() {
        assertThat(Masking.formatBusinessNo("1234567890")).isEqualTo("123-45-67890");
        assertThat(Masking.formatBusinessNo("123456789")).isEqualTo("123456789");
        assertThat(Masking.formatBusinessNo(null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"pass1234!, pa****", "abc, ab****", "staff01, st****", "ab, ****", "a, ****", "'', ****", "'  가나다라  ', 가나****"})
    @DisplayName("로그인 아이디(T08-02b): 앞 2글자만 남기고 뒤는 길이와 관계없이 **** (비밀번호 길이도 드러내지 않음), 2글자 이하는 통째로")
    void loginId(String input, String expected) {
        assertThat(Masking.loginId(input)).isEqualTo(expected);
    }

    @Test
    @DisplayName("로그인 아이디: null 은 null, 긴 값도 6글자로 (원문 뒷부분이 새지 않음)")
    void loginIdNullAndLong() {
        assertThat(Masking.loginId(null)).isNull();
        assertThat(Masking.loginId("MySecretPassword!2026")).isEqualTo("My****").doesNotContain("Secret");
    }
}
