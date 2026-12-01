package com.hairlounge.mirae.domain.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 세션 ID·Refresh Token 생성과 해시. (T01-03, 설계: docs/02-architecture.md 4.2)
 *
 * <ul>
 *   <li>세션 ID·Refresh Token: 256bit 암호학적 난수(SecureRandom) → URL·쿠키에 안전한 Base64URL 문자열</li>
 *   <li>Refresh Token 은 Redis 에 <b>SHA-256 해시만</b> 저장한다. Redis 내용이 유출돼도 토큰으로 쓸 수 없다.
 *       (Refresh Token 은 이미 256bit 난수라 추측이 불가능하므로 BCrypt 같은 느린 해시가 필요 없다)</li>
 * </ul>
 */
public final class SecureTokens {

    /** 256bit */
    private static final int TOKEN_BYTES = 32;

    private static final SecureRandom RANDOM = new SecureRandom();

    private SecureTokens() {
    }

    /** 새 무작위 토큰 (256bit, Base64URL, 패딩 없음 — 43자) */
    public static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 해시 (소문자 16진수 64자) */
    public static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // 모든 Java 구현은 SHA-256 을 반드시 제공하므로 발생하지 않는다
            throw new IllegalStateException("SHA-256 을 사용할 수 없습니다.", e);
        }
    }
}
