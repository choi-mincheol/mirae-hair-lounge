package com.hairlounge.mirae.global.util;

/**
 * 개인정보 마스킹·전화번호 표시 도우미. (T04-01 — ISMS P-2 화면 마스킹, L-4 로그 마스킹)
 *
 * <p>목록 응답·로그·{@code toString} 에 개인정보 원문이 나가지 않게 할 때 쓴다. 모든 메서드는 null 을 받으면 null 을 돌려준다.</p>
 * <ul>
 *   <li>{@link #name}: 이름 가운데를 가린다 — {@code 김철희 → 김*희}, {@code 남궁민수 → 남**수}, {@code 김희 → 김*}</li>
 *   <li>{@link #phone}: 숫자만 저장된 전화번호의 가운데 국번을 가린다 — {@code 01012345678 → 010-****-5678}</li>
 *   <li>{@link #formatPhone}: 마스킹 없이 하이픈만 넣는다 (매장 전화·원문 조회용) — {@code 0212345678 → 02-1234-5678}</li>
 *   <li>{@link #formatBusinessNo}: 사업자번호 표시 — {@code 1234567890 → 123-45-67890}</li>
 *   <li>{@link #loginId}: 입력된 아이디(없는 계정 시도 — 비밀번호를 잘못 넣었을 수 있음)를 가린다 — {@code pass1234! → pa****} (T08-02b)</li>
 * </ul>
 */
public final class Masking {

    /** 가린 글자 */
    private static final char MASK = '*';

    /** 서울 지역번호 — 02 는 두 자리라 다른 번호와 나누는 위치가 다르다 */
    private static final String SEOUL_AREA_CODE = "02";

    private Masking() {
    }

    /**
     * 이름을 마스킹한다: 첫 글자와 (3자 이상이면) 마지막 글자만 남기고 가운데를 {@code *} 로 바꾼다.
     * 한 글자 이름은 통째로 가린다. 앞뒤 공백은 지운다.
     *
     * @return 마스킹된 이름. null·공백뿐이면 null
     */
    public static String name(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        // 한글은 BMP 안이지만, 이모지 등 보조 문자도 한 글자로 세도록 코드 포인트 단위로 다룬다
        int[] chars = value.strip().codePoints().toArray();
        if (chars.length == 1) {
            return String.valueOf(MASK);
        }
        StringBuilder masked = new StringBuilder().appendCodePoint(chars[0]);
        if (chars.length == 2) {
            return masked.append(MASK).toString();
        }
        masked.repeat(MASK, chars.length - 2);
        return masked.appendCodePoint(chars[chars.length - 1]).toString();
    }

    /**
     * 전화번호를 마스킹한다 — 가운데 국번을 같은 자릿수의 {@code *} 로. 예) {@code 010-****-5678}, {@code 02-***-4567}
     *
     * <p>입력은 숫자만 저장된 값(DB 형식). 형식에 맞지 않는 값(숫자 아님·자릿수 이상)은 원문이 새지 않도록
     * 마지막 4자리만 남기고 모두 가린다.</p>
     *
     * @return 마스킹된 번호. null 이면 null
     */
    public static String phone(String digits) {
        String[] parts = splitPhone(digits);
        if (parts == null) {
            return digits == null ? null : maskAllButLast4(digits);
        }
        return parts[0] + "-" + String.valueOf(MASK).repeat(parts[1].length()) + "-" + parts[2];
    }

    /**
     * 전화번호에 하이픈을 넣는다 (마스킹 없음). 예) {@code 01012345678 → 010-1234-5678}
     *
     * @return 하이픈 넣은 번호. 형식에 맞지 않으면 받은 값 그대로, null 이면 null
     */
    public static String formatPhone(String digits) {
        String[] parts = splitPhone(digits);
        return parts == null ? digits : String.join("-", parts);
    }

    /**
     * 로그인 시도에 입력된 아이디를 가린다 — 앞 2글자만 남기고 뒤는 <b>길이와 관계없이</b> {@code ****} (T08-02b, 접속기록 화면).
     * 없는 계정으로 시도한 값은 비밀번호를 아이디 칸에 잘못 넣은 것일 수 있어 길이도 드러내지 않는다. 2글자 이하면 통째로 가린다.
     *
     * @return 가린 값. null 이면 null
     */
    public static String loginId(String value) {
        if (value == null) {
            return null;
        }
        int[] chars = value.strip().codePoints().toArray();
        String hidden = String.valueOf(MASK).repeat(4);
        if (chars.length <= 2) {
            return hidden;
        }
        return new StringBuilder().appendCodePoint(chars[0]).appendCodePoint(chars[1]).append(hidden).toString();
    }

    /**
     * 사업자등록번호에 하이픈을 넣는다. 예) {@code 1234567890 → 123-45-67890}
     *
     * @return 하이픈 넣은 번호. 10자리 숫자가 아니면 받은 값 그대로, null 이면 null
     */
    public static String formatBusinessNo(String digits) {
        if (digits == null || !digits.matches("\\d{10}")) {
            return digits;
        }
        return digits.substring(0, 3) + "-" + digits.substring(3, 5) + "-" + digits.substring(5);
    }

    /**
     * 숫자만 있는 전화번호(9~11자리)를 [지역·통신사 번호, 국번, 끝 4자리] 로 나눈다.
     * 02 로 시작하면 앞 2자리, 그 밖은 앞 3자리가 첫 부분이다. 국번은 3~4자리.
     *
     * @return 세 부분. 형식에 맞지 않으면 null
     */
    private static String[] splitPhone(String digits) {
        if (digits == null || !digits.matches("0\\d{8,10}")) {
            return null;
        }
        int headLength = digits.startsWith(SEOUL_AREA_CODE) ? 2 : 3;
        int middleLength = digits.length() - headLength - 4;
        if (middleLength < 3 || middleLength > 4) {
            return null;
        }
        return new String[]{digits.substring(0, headLength), digits.substring(headLength, headLength + middleLength),
                digits.substring(headLength + middleLength)};
    }

    /** 형식을 모르는 값 — 마지막 4자만 남기고 가린다 (4자 이하면 모두 가림) */
    private static String maskAllButLast4(String value) {
        int keep = value.length() > 4 ? 4 : 0;
        return String.valueOf(MASK).repeat(value.length() - keep) + value.substring(value.length() - keep);
    }
}
