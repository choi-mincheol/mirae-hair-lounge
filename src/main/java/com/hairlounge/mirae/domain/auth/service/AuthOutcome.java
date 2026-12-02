package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.global.security.LoginUser;

/**
 * 요청 인증 결과. ({@link AuthSessionService#authenticate}, T01-05)
 *
 * @param user              인증된 사용자 (인증 실패면 null)
 * @param newAccessToken    새로 발급한 Access Token — 쿠키로 내려줘야 함 (재발급하지 않았으면 null)
 * @param newRefreshToken   새로 발급한 Refresh Token — 쿠키로 내려줘야 함 (회전하지 않았으면 null)
 * @param clearCookies      true 면 인증 쿠키를 지운다 (Refresh Token 이 무효·탈취 의심·세션 만료)
 */
public record AuthOutcome(LoginUser user, String newAccessToken, String newRefreshToken, boolean clearCookies) {

    /** 인증하지 않음 (쿠키는 그대로) */
    public static AuthOutcome anonymous() {
        return new AuthOutcome(null, null, null, false);
    }

    /** 인증하지 않고 쿠키를 지움 */
    public static AuthOutcome clear() {
        return new AuthOutcome(null, null, null, true);
    }

    /** 기존 Access Token 으로 인증 */
    public static AuthOutcome authenticated(LoginUser user) {
        return new AuthOutcome(user, null, null, false);
    }

    /** 토큰 재발급(회전) 후 인증 */
    public static AuthOutcome refreshed(LoginUser user, String accessToken, String refreshToken) {
        return new AuthOutcome(user, accessToken, refreshToken, false);
    }

    /** 토큰 원문을 가린 문자열 (ISMS L-4) */
    @Override
    public String toString() {
        return "AuthOutcome[user=" + user + ", newAccessToken=" + (newAccessToken == null ? "null" : "[PROTECTED]")
                + ", newRefreshToken=" + (newRefreshToken == null ? "null" : "[PROTECTED]") + ", clearCookies=" + clearCookies + "]";
    }
}
