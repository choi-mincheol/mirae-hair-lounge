package com.hairlounge.mirae.domain.auth.service;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 인증 쿠키 생성. (T01-03, 설계: docs/02-architecture.md 4.1·4.2)
 *
 * <table>
 *   <caption>쿠키 속성</caption>
 *   <tr><th>속성</th><th>값</th><th>이유</th></tr>
 *   <tr><td>HttpOnly</td><td>항상</td><td>JS(document.cookie)로 읽을 수 없음 → XSS 가 나도 토큰 탈취 불가 (ISMS W-4)</td></tr>
 *   <tr><td>SameSite</td><td>Strict</td><td>다른 사이트에서 시작된 요청에는 쿠키를 보내지 않음 → CSRF 1차 방어 (ISMS W-3)</td></tr>
 *   <tr><td>Path</td><td>/</td><td>화면·API 모두에서 인증</td></tr>
 *   <tr><td>Secure</td><td>설정값</td><td>HTTPS 에서만 전송. 루프백 HTTP 운영이라 기본 false ({@code mirae.auth.cookie-secure})</td></tr>
 *   <tr><td>Max-Age</td><td>없음 (세션 쿠키)</td><td>브라우저를 닫으면 사라짐 → 공용 PC 에서 로그인 상태가 남지 않음 (사용자 승인 2026-12-01)</td></tr>
 * </table>
 */
@Component
public class AuthCookieWriter {

    /** Access Token 쿠키 이름 */
    public static final String ACCESS_TOKEN_COOKIE = "MIRAE_AT";

    /** Refresh Token 쿠키 이름 */
    public static final String REFRESH_TOKEN_COOKIE = "MIRAE_RT";

    private final AuthProperties properties;

    public AuthCookieWriter(AuthProperties properties) {
        this.properties = properties;
    }

    /**
     * 로그인 성공 시 내려줄 Set-Cookie 헤더 값들.
     *
     * @return [Access Token 쿠키, Refresh Token 쿠키]
     */
    public List<String> loginCookies(String accessToken, String refreshToken) {
        return List.of(
                cookie(ACCESS_TOKEN_COOKIE, accessToken).toString(),
                cookie(REFRESH_TOKEN_COOKIE, refreshToken).toString());
    }

    /**
     * 재발급 시 내려줄 Set-Cookie 헤더 값들. (T01-05)
     *
     * @param refreshToken 회전하지 않았으면(유예 시간) null — Access Token 쿠키만 내려준다
     */
    public List<String> refreshedCookies(String accessToken, String refreshToken) {
        return refreshToken == null
                ? List.of(cookie(ACCESS_TOKEN_COOKIE, accessToken).toString())
                : loginCookies(accessToken, refreshToken);
    }

    /** 인증 쿠키를 지우는 Set-Cookie 헤더 값들 (Max-Age=0) — 로그아웃·무효 토큰 (T01-05) */
    public List<String> clearCookies() {
        return List.of(expired(ACCESS_TOKEN_COOKIE).toString(), expired(REFRESH_TOKEN_COOKIE).toString());
    }

    private ResponseCookie expired(String name) {
        return ResponseCookie.from(name, "")
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path("/")
                .maxAge(0)
                .build();
    }

    private ResponseCookie cookie(String name, String value) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path("/")
                .build();
    }
}
