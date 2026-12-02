package com.hairlounge.mirae.domain.user.dto;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;

import java.time.OffsetDateTime;

/**
 * 사용자 상세. (T02-01 — F-USER-01, 비밀번호 해시는 포함하지 않는다)
 *
 * @param failedLoginCount  연속 로그인 실패 횟수
 * @param lockedUntil       잠금 해제 예정 일시 (잠기지 않았으면 null)
 * @param passwordChangedAt 마지막 비밀번호 변경 일시
 */
public record UserDetailResponse(long userId, String loginId, String userName, UserRole role, UserStatus status,
                                 int failedLoginCount, OffsetDateTime lockedUntil, boolean mustChangePassword,
                                 OffsetDateTime passwordChangedAt, OffsetDateTime lastLoginAt,
                                 OffsetDateTime createdAt, OffsetDateTime updatedAt) {

    /** 계정 정보에서 만든다 (해시 제외) */
    public static UserDetailResponse from(AppUser user) {
        return new UserDetailResponse(user.userId(), user.loginId(), user.userName(), user.role(), user.status(),
                user.failedLoginCount(), user.lockedUntil(), user.mustChangePassword(), user.passwordChangedAt(),
                user.lastLoginAt(), user.createdAt(), user.updatedAt());
    }
}
