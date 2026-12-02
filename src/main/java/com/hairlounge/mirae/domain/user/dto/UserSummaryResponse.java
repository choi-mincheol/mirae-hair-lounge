package com.hairlounge.mirae.domain.user.dto;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;

import java.time.OffsetDateTime;

/**
 * 사용자 목록 항목. (T02-01 — F-USER-01)
 *
 * <p>Mapper 가 이 형태로 바로 조회한다 — 비밀번호 해시는 목록 조회에서 읽지도 않는다.</p>
 *
 * @param mustChangePassword 임시 비밀번호 상태 (첫 로그인·초기화 후 아직 변경 안 함)
 * @param lastLoginAt        최근 로그인 일시 (한 번도 없으면 null)
 */
public record UserSummaryResponse(long userId, String loginId, String userName, UserRole role, UserStatus status,
                                  boolean mustChangePassword, OffsetDateTime lastLoginAt, OffsetDateTime createdAt) {
}
