package com.hairlounge.mirae.global.security.jwt;

import org.springframework.boot.context.properties.ConfigurationProperties;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.util.Base64;

/**
 * JWT 설정 ({@code mirae.jwt.*}). (T01-02, 설계: docs/02-architecture.md 4.2, ISMS C-3)
 *
 * <p><b>시크릿 규칙 — 어기면 앱이 기동되지 않는다 (기본값 금지)</b></p>
 * <ul>
 *   <li>값은 저장소 밖 {@code ~/.mirae/mirae.env} 의 {@code MIRAE_JWT_SECRET} (application.yml 에는 참조만)</li>
 *   <li>Base64 형식, 디코딩 후 {@value #MIN_SECRET_BYTES}바이트(256bit) 이상 — HS256 서명 키 최소 길이</li>
 *   <li>생성 방법: {@code openssl rand -base64 48} (384bit)</li>
 * </ul>
 * 약한 시크릿으로 조용히 동작하는 것보다, 기동 시점에 원인과 해결 방법을 알려 주고 멈추는 편이 안전하다.
 *
 * <p><b>보안:</b> {@link #toString()} 은 시크릿을 가린다. (설정 객체가 로그·오류 메시지에 찍혀도 노출되지 않게, ISMS L-4)</p>
 *
 * @param secret         HS256 서명 키 (Base64)
 * @param accessTokenTtl Access Token 유효시간 (설계: 15분)
 * @param issuer         발급자(iss) — 다른 시스템이 같은 키로 만든 토큰과 구분
 */
@ConfigurationProperties("mirae.jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, String issuer) {

    /** HS256 키 최소 길이 (256bit) */
    static final int MIN_SECRET_BYTES = 32;

    private static final String HOW_TO_CREATE = " 생성 방법: openssl rand -base64 48 → ~/.mirae/mirae.env 의 MIRAE_JWT_SECRET 에 넣고 다시 실행하세요.";

    /** 설정 값 검증 — 실패하면 설정 바인딩 오류로 앱 기동이 중단된다. (오류 메시지에 시크릿 값은 넣지 않는다) */
    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("JWT 시크릿(MIRAE_JWT_SECRET)이 설정되지 않았습니다." + HOW_TO_CREATE);
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("JWT 시크릿(MIRAE_JWT_SECRET)이 Base64 형식이 아닙니다." + HOW_TO_CREATE);
        }
        if (key.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT 시크릿(MIRAE_JWT_SECRET)이 너무 짧습니다. 256bit(32바이트) 이상이어야 합니다. (현재 "
                    + key.length * 8 + "bit)" + HOW_TO_CREATE);
        }
        if (accessTokenTtl == null || accessTokenTtl.isZero() || accessTokenTtl.isNegative()) {
            throw new IllegalArgumentException("mirae.jwt.access-token-ttl 은 0보다 커야 합니다.");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("mirae.jwt.issuer 가 비어 있습니다.");
        }
    }

    /** HS256 서명 키 */
    public SecretKey secretKey() {
        return new SecretKeySpec(Base64.getDecoder().decode(secret.trim()), "HmacSHA256");
    }

    /** 시크릿을 가린 문자열 */
    @Override
    public String toString() {
        return "JwtProperties[secret=[PROTECTED], accessTokenTtl=" + accessTokenTtl + ", issuer=" + issuer + "]";
    }
}
