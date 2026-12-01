package com.hairlounge.mirae.global.security;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 비밀번호 작성 규칙 검증기. (T01-01, ISMS A-2 — docs/05-security-isms.md, docs/menus/M01-auth.md)
 *
 * <p><b>규칙</b> (2026-12-01 승인)</p>
 * <ol>
 *   <li>필수 입력, 최대 {@value #MAX_LENGTH}자</li>
 *   <li>영문(대소문자 구분 없이 1종), 숫자, 특수문자 중
 *       <b>3종 이상이면 8자 이상</b>, <b>2종이면 10자 이상</b> (1종은 길이와 관계없이 불가)</li>
 *   <li>사용 가능 문자: 영문·숫자·키보드 특수문자(공백을 제외한 ASCII {@code !} ~ {@code ~})</li>
 *   <li>아이디를 포함할 수 없음 (대소문자 무시)</li>
 *   <li>같은 문자를 3번 이상 연속으로 쓸 수 없음 (예: {@code aaa}, {@code 111})</li>
 * </ol>
 *
 * <p>현재 비밀번호와 동일 금지·직전 비밀번호 재사용 금지는 저장된 해시와 비교해야 하므로
 * 비밀번호 변경 서비스(T01-06)에서 따로 검사한다.</p>
 *
 * <p><b>보안:</b> 검증 결과(위반 항목)에는 입력한 비밀번호가 들어가지 않으며, 이 클래스는 비밀번호를 로그로 남기지 않는다. (ISMS L-4)</p>
 */
@Component
public class PasswordPolicy {

    /** 최대 길이 — BCrypt 는 72바이트까지만 사용하므로 그보다 짧게 둔다 */
    public static final int MAX_LENGTH = 64;

    /** 3종 이상 조합 시 최소 길이 */
    static final int MIN_LENGTH_THREE_KINDS = 8;

    /** 2종 조합 시 최소 길이 */
    static final int MIN_LENGTH_TWO_KINDS = 10;

    /** 같은 문자 연속 허용 한도 (이 횟수 이상 연속이면 위반) */
    static final int MAX_REPEAT = 3;

    /**
     * 비밀번호를 검사해 위반 항목을 모두 돌려준다. 비어 있으면 규칙을 모두 지킨 것이다.
     *
     * <p>위반 항목을 한꺼번에 돌려주는 이유: 사용자가 하나 고칠 때마다 다른 오류를 새로 보는 일이 없도록
     * 화면에서 남은 규칙을 한 번에 보여 주기 위함이다.</p>
     *
     * @param password 검사할 비밀번호 (평문)
     * @param loginId  사용자 아이디 — 포함 여부 검사용. 없으면(등록 전 등) null 가능
     * @return 위반 항목 목록 (없으면 빈 목록)
     */
    public List<PasswordPolicyViolation> validate(String password, String loginId) {
        List<PasswordPolicyViolation> violations = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            violations.add(PasswordPolicyViolation.REQUIRED);
            return violations;
        }
        if (password.length() > MAX_LENGTH) {
            violations.add(PasswordPolicyViolation.TOO_LONG);
        }
        if (!password.chars().allMatch(PasswordPolicy::isAllowedCharacter)) {
            violations.add(PasswordPolicyViolation.INVALID_CHARACTER);
        }
        if (!hasEnoughCombination(password)) {
            violations.add(PasswordPolicyViolation.WEAK_COMBINATION);
        }
        if (containsLoginId(password, loginId)) {
            violations.add(PasswordPolicyViolation.CONTAINS_LOGIN_ID);
        }
        if (hasRepeatedCharacter(password)) {
            violations.add(PasswordPolicyViolation.REPEATED_CHARACTER);
        }
        return violations;
    }

    /** 규칙을 모두 지켰는지 여부 */
    public boolean isValid(String password, String loginId) {
        return validate(password, loginId).isEmpty();
    }

    /** 공백을 제외한 출력 가능한 ASCII 문자 ({@code !}(0x21) ~ {@code ~}(0x7E)) */
    private static boolean isAllowedCharacter(int ch) {
        return ch >= '!' && ch <= '~';
    }

    /** 문자 종류 수에 따른 최소 길이를 만족하는지 */
    private static boolean hasEnoughCombination(String password) {
        boolean letter = false;
        boolean digit = false;
        boolean special = false;
        for (char ch : password.toCharArray()) {
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) {
                letter = true;
            } else if (ch >= '0' && ch <= '9') {
                digit = true;
            } else if (isAllowedCharacter(ch)) {
                special = true;
            }
        }
        int kinds = (letter ? 1 : 0) + (digit ? 1 : 0) + (special ? 1 : 0);
        return (kinds >= 3 && password.length() >= MIN_LENGTH_THREE_KINDS)
                || (kinds == 2 && password.length() >= MIN_LENGTH_TWO_KINDS);
    }

    /** 아이디 포함 여부 (대소문자 무시). 아이디가 없으면 검사하지 않는다 */
    private static boolean containsLoginId(String password, String loginId) {
        if (loginId == null || loginId.isBlank()) {
            return false;
        }
        return password.toLowerCase(Locale.ROOT).contains(loginId.trim().toLowerCase(Locale.ROOT));
    }

    /** 같은 문자가 {@value #MAX_REPEAT}번 이상 연속되는지 */
    private static boolean hasRepeatedCharacter(String password) {
        int run = 1;
        for (int i = 1; i < password.length(); i++) {
            run = password.charAt(i) == password.charAt(i - 1) ? run + 1 : 1;
            if (run >= MAX_REPEAT) {
                return true;
            }
        }
        return false;
    }
}
