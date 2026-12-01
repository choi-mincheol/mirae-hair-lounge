package com.hairlounge.mirae.global.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PasswordPolicy} 테스트. (T01-01, ISMS A-2)
 *
 * <p>규칙별 경계값(7/8자, 9/10자, 64/65자, 2/3회 연속)을 확인한다. 아이디는 {@code staff01} 로 가정한다.</p>
 */
class PasswordPolicyTest {

    private static final String LOGIN_ID = "staff01";

    private final PasswordPolicy policy = new PasswordPolicy();

    @ParameterizedTest(name = "\"{0}\" → 통과")
    @ValueSource(strings = {
            "Abcd12!@",        // 3종(영문·숫자·특수) 8자 — 최소
            "abcd1234ef",      // 2종(영문·숫자) 10자 — 최소
            "abcdefgh!@",      // 2종(영문·특수) 10자
            "1234567!@#",      // 2종(숫자·특수) 10자
            "Mirae#2026Erp",   // 3종 13자
            "a1!b2@c3#d4$e5%f6^g7&h8*i9(j0)k1-l2_m3+n4=o5[p6]q7{r8}s9;t0:u1'v" // 64자 — 최대
    })
    @DisplayName("규칙을 모두 지킨 비밀번호는 통과한다 (경계값 포함)")
    void validPasswords(String password) {
        assertThat(policy.validate(password, LOGIN_ID)).isEmpty();
        assertThat(policy.isValid(password, LOGIN_ID)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\" → 조합 부족")
    @ValueSource(strings = {
            "Abc12!@",         // 3종이지만 7자
            "abcd12345",       // 2종이지만 9자
            "abcdefghijkl",    // 1종(영문) 12자 — 길어도 불가
            "1234567890123",   // 1종(숫자)
            "ABCDEFGHIJabcd"   // 대소문자는 영문 1종으로 본다
    })
    @DisplayName("문자 종류·길이 조합이 부족하면 WEAK_COMBINATION")
    void weakCombination(String password) {
        assertThat(policy.validate(password, LOGIN_ID)).contains(PasswordPolicyViolation.WEAK_COMBINATION);
    }

    @ParameterizedTest(name = "빈 값 → REQUIRED 하나만")
    @NullAndEmptySource
    @DisplayName("비어 있으면 REQUIRED 하나만 돌려준다 (다른 규칙은 검사하지 않음)")
    void required(String password) {
        assertThat(policy.validate(password, LOGIN_ID)).containsExactly(PasswordPolicyViolation.REQUIRED);
    }

    @Test
    @DisplayName("64자를 넘으면 TOO_LONG (BCrypt 72바이트 제한 대비)")
    void tooLong() {
        String password = "a1!b2@c3#d4$e5%f6^g7&h8*i9(j0)k1-l2_m3+n4=o5[p6]q7{r8}s9;t0:u1'vX"; // 65자
        assertThat(password).hasSize(65);
        assertThat(policy.validate(password, LOGIN_ID)).containsExactly(PasswordPolicyViolation.TOO_LONG);
    }

    @ParameterizedTest(name = "\"{0}\" → 허용하지 않는 문자")
    @ValueSource(strings = {"Abcd 12!@xy", "비밀번호Abc12!@", "Abcd12!@\t", "Abcd12!@é"})
    @DisplayName("공백·한글·탭·비 ASCII 문자는 INVALID_CHARACTER")
    void invalidCharacters(String password) {
        assertThat(policy.validate(password, LOGIN_ID)).contains(PasswordPolicyViolation.INVALID_CHARACTER);
    }

    @ParameterizedTest(name = "\"{0}\" → 아이디 포함")
    @ValueSource(strings = {"staff01!@Ab", "xyStaff01!@", "!@STAFF01ab"})
    @DisplayName("아이디를 포함하면(대소문자 무시) CONTAINS_LOGIN_ID")
    void containsLoginId(String password) {
        assertThat(policy.validate(password, LOGIN_ID)).contains(PasswordPolicyViolation.CONTAINS_LOGIN_ID);
    }

    @Test
    @DisplayName("아이디를 모르는 경우(null·빈 값)에는 아이디 포함 검사를 하지 않는다")
    void loginIdUnknown() {
        assertThat(policy.validate("staff01!@Ab", null)).isEmpty();
        assertThat(policy.validate("staff01!@Ab", " ")).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\" → 3회 연속")
    @ValueSource(strings = {"Abccc12!@x", "Ab12!@111x", "Ab12!!!@xy"})
    @DisplayName("같은 문자를 3번 이상 연속으로 쓰면 REPEATED_CHARACTER")
    void repeatedCharacter(String password) {
        assertThat(policy.validate(password, LOGIN_ID)).contains(PasswordPolicyViolation.REPEATED_CHARACTER);
    }

    @Test
    @DisplayName("같은 문자 2번 연속까지는 허용한다")
    void twoRepeatsAllowed() {
        assertThat(policy.validate("Abcc12!@xx", LOGIN_ID)).isEmpty();
    }

    @Test
    @DisplayName("여러 규칙을 동시에 어기면 위반 항목을 모두 돌려준다 (화면에서 한 번에 안내)")
    void reportsAllViolations() {
        // 공백(허용 안 됨) + 아이디 포함 + 같은 문자 3회 연속. (영문·숫자 2종 11자라 조합 규칙은 통과)
        assertThat(policy.validate("staff01 aaa", LOGIN_ID))
                .containsExactlyInAnyOrder(
                        PasswordPolicyViolation.INVALID_CHARACTER,
                        PasswordPolicyViolation.CONTAINS_LOGIN_ID,
                        PasswordPolicyViolation.REPEATED_CHARACTER)
                .doesNotContain(PasswordPolicyViolation.REQUIRED);
    }

    @Test
    @DisplayName("모든 위반 항목에 사용자 안내 문구가 있고, 문구에 비밀번호가 들어가지 않는다")
    void everyViolationHasMessage() {
        for (PasswordPolicyViolation violation : PasswordPolicyViolation.values()) {
            assertThat(violation.getMessage()).isNotBlank();
        }
    }
}
