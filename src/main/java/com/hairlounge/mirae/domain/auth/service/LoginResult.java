package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.dto.LoginResponse;

/**
 * 로그인 처리 결과 — 응답 본문과 쿠키로 내려줄 토큰. ({@link LoginService#login})
 *
 * <p><b>보안:</b> {@link #toString()} 은 토큰을 가린다. (결과 객체가 로그에 찍혀도 토큰이 노출되지 않게, ISMS L-4)</p>
 *
 * @param response     응답 본문 (토큰·해시 없음)
 * @param accessToken  Access Token (JWT) — 쿠키 MIRAE_AT
 * @param refreshToken Refresh Token (난수 원문) — 쿠키 MIRAE_RT. 서버(Redis)에는 해시만 저장됨
 */
public record LoginResult(LoginResponse response, String accessToken, String refreshToken) {

    @Override
    public String toString() {
        return "LoginResult[response=" + response + ", accessToken=[PROTECTED], refreshToken=[PROTECTED]]";
    }
}
