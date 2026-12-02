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
 *   <li>Refresh Token 형식 (T01-05): {@code {세션ID}.{256bit 난수}} — Access Token 이 없거나 만료돼도 세션을 찾을 수 있게
 *       세션 ID 를 앞에 붙인다. 세션 ID 만으로는 아무것도 할 수 없다 (뒤의 난수까지 맞아야 함)</li>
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

    /** 세션의 Refresh Token 을 만든다: {@code {sessionId}.{난수}} (T01-05) */
    public static String newRefreshToken(String sessionId) {
        return sessionId + "." + newToken();
    }

    /**
     * Refresh Token 에서 세션 ID 를 꺼낸다. 형식이 맞지 않으면 null.
     * (세션 ID 와 난수는 Base64URL 이라 '.' 을 포함하지 않는다)
     */
    public static String sessionIdOf(String refreshToken) {
        if (refreshToken == null) {
            return null;
        }
        int dot = refreshToken.indexOf('.');
        if (dot <= 0 || dot == refreshToken.length() - 1 || refreshToken.indexOf('.', dot + 1) != -1) {
            return null;
        }
        return refreshToken.substring(0, dot);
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
