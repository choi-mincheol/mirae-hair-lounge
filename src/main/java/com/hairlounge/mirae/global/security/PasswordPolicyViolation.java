package com.hairlounge.mirae.global.security;

/**
 * 비밀번호 작성 규칙 위반 항목. (T01-01, ISMS A-2 — {@link PasswordPolicy})
 *
 * <p>위반 항목별 안내 문구를 함께 둔다. 비밀번호 변경 화면(T01-06)에서 입력 중 규칙 충족 여부를 보여 주고,
 * API 오류 응답의 {@code errors[].reason} 으로도 쓴다. 문구에는 입력한 비밀번호를 절대 넣지 않는다.</p>
 */
public enum PasswordPolicyViolation {

    /** 비어 있음 */
    REQUIRED("비밀번호를 입력해 주세요."),

    /** 64자 초과 — BCrypt 는 72바이트를 넘는 부분을 무시하므로 그보다 짧게 제한한다 */
    TOO_LONG("비밀번호는 " + PasswordPolicy.MAX_LENGTH + "자 이하로 입력해 주세요."),

    /** 허용하지 않는 문자(한글·공백 등) — 입력기 상태에 따라 같은 비밀번호가 다르게 입력되는 사고 방지 */
    INVALID_CHARACTER("비밀번호는 영문, 숫자, 특수문자(공백 제외)만 사용할 수 있습니다."),

    /** 문자 종류·길이 조합 부족 */
    WEAK_COMBINATION("영문·숫자·특수문자 중 3종류 이상을 섞으면 8자 이상, 2종류를 섞으면 10자 이상이어야 합니다."),

    /** 아이디 포함 (대소문자 무시) */
    CONTAINS_LOGIN_ID("비밀번호에 아이디를 포함할 수 없습니다."),

    /** 같은 문자 3번 이상 연속 (예: aaa, 111) */
    REPEATED_CHARACTER("같은 문자를 3번 이상 연속으로 쓸 수 없습니다.");

    private final String message;

    PasswordPolicyViolation(String message) {
        this.message = message;
    }

    /** 사용자에게 보여 줄 안내 문구 */
    public String getMessage() {
        return message;
    }
}
