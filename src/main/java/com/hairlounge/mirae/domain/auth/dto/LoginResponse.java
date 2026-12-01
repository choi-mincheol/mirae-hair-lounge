package com.hairlounge.mirae.domain.auth.dto;

import com.hairlounge.mirae.domain.user.domain.UserRole;

/**
 * 로그인 성공 응답 본문. (F-AUTH-01, docs/menus/M01-auth.md 3장)
 *
 * <p>토큰은 본문이 아닌 HttpOnly 쿠키로만 내려준다(JS 가 읽을 수 없게). 비밀번호 해시도 포함하지 않는다.</p>
 *
 * @param userId             사용자 ID
 * @param userName           사용자 이름 (상단 바 표시용)
 * @param role               역할
 * @param mustChangePassword true 면 화면이 비밀번호 변경 화면으로 보낸다 (T01-06)
 */
public record LoginResponse(long userId, String userName, UserRole role, boolean mustChangePassword) {
}
