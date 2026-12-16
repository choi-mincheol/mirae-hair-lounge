package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.dto.LoginResponse;
import com.hairlounge.mirae.global.security.LoginUser;

/**
 * 로그인 처리 결과 — 응답 본문과 세션에 저장할 로그인 사용자. ({@link LoginService#login}, T11-01)
 *
 * <p>비밀 값(비밀번호·세션 ID)은 담지 않는다. 세션은 컨트롤러가 {@link LoginSessionManager#start} 로 만든다.</p>
 *
 * @param response 응답 본문 (사용자 요약)
 * @param user     세션의 보안 컨텍스트에 저장할 로그인 사용자
 */
public record LoginResult(LoginResponse response, LoginUser user) {
}
