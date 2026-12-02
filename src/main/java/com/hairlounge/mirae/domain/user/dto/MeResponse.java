package com.hairlounge.mirae.domain.user.dto;

import com.hairlounge.mirae.domain.user.domain.UserRole;

/**
 * 내 정보 응답. ({@code GET /api/v1/users/me}, T01-06 — docs/menus/M01-auth.md 3장)
 *
 * <p>비밀번호 해시는 포함하지 않는다.</p>
 *
 * @param userId             사용자 ID
 * @param loginId            로그인 아이디 (비밀번호 변경 화면에서 "아이디 포함 금지" 실시간 검사에 사용)
 * @param userName           사용자 이름
 * @param role               역할
 * @param mustChangePassword 비밀번호 변경 필요 (첫 로그인·초기화)
 * @param passwordExpired    마지막 변경 후 90일 경과 — 변경 권고 (ISMS A-7, 강제 아님)
 */
public record MeResponse(long userId, String loginId, String userName, UserRole role, boolean mustChangePassword,
                         boolean passwordExpired) {
}
