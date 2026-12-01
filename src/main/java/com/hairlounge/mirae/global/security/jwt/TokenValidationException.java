package com.hairlounge.mirae.global.security.jwt;

/**
 * Access Token 검증 실패. ({@link JwtProvider#parse}, T01-02)
 *
 * <p>실패를 두 가지로 나눈다. 인증 필터(T01-04/05)가 다르게 처리해야 하기 때문이다.</p>
 * <ul>
 *   <li>{@link Reason#EXPIRED}: 정상 발급된 토큰이 시간이 지나 만료됨 → Refresh Token 으로 재발급 시도</li>
 *   <li>{@link Reason#INVALID}: 서명 불일치(위조·변조), 형식 오류, 허용하지 않는 알고리즘, 발급자·필수 클레임 이상 → 즉시 거부</li>
 * </ul>
 *
 * <p>메시지에는 토큰 원문을 넣지 않는다. (로그에 토큰이 남지 않게, ISMS L-4)
 * Spring Security 의 {@code org.springframework.security.oauth2.jwt.JwtValidationException} 과 이름이 겹치지 않게 별도 이름을 쓴다.</p>
 */
public class TokenValidationException extends RuntimeException {

    /** 실패 사유 */
    public enum Reason {
        /** 만료 (서명·형식은 정상) */
        EXPIRED,
        /** 위조·변조·형식 오류 등 신뢰할 수 없는 토큰 */
        INVALID
    }

    private final Reason reason;

    public TokenValidationException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public TokenValidationException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
