package com.hairlounge.mirae.domain.user.domain;

import java.time.OffsetDateTime;

/**
 * 사용자(로그인 계정) 도메인 모델 — {@code app_user} 테이블 한 행. (T01-01, 명세: docs/tables/app_user.md)
 *
 * <p>Spring Security 의 {@code User} 와 이름이 겹치지 않도록 {@code AppUser} 로 둔다.
 * MyBatis 가 컬럼명(snake_case)을 생성자 인자명(camelCase)에 맞춰 만든다. (mybatis.configuration.arg-name-based-constructor-auto-mapping)</p>
 *
 * <p><b>보안:</b> {@code passwordHash} 는 비밀번호 해시라 응답·로그에 나가면 안 된다. (ISMS A-3, L-4)
 * record 의 기본 {@code toString()} 은 모든 필드를 출력하므로, 로그에 객체를 그대로 찍어도 해시가 보이지 않도록 재정의한다.
 * API 응답에는 이 객체를 직접 쓰지 않고 해시가 없는 응답 DTO 로 변환한다. (T02-01)</p>
 *
 * @param userId             사용자 ID
 * @param loginId            로그인 아이디 (영문 소문자·숫자 4~20자)
 * @param passwordHash       BCrypt 해시 ({bcrypt}$2a$12$...) — 출력 금지
 * @param userName           사용자 이름
 * @param role               역할
 * @param status             계정 상태
 * @param failedLoginCount   연속 로그인 실패 횟수
 * @param lockedUntil        잠금 해제 예정 시각 (잠기지 않았으면 null)
 * @param mustChangePassword 다음 로그인 시 비밀번호 변경 강제 여부
 * @param passwordChangedAt  최근 비밀번호 변경 시각
 * @param lastLoginAt        최근 로그인 성공 시각
 * @param createdAt          등록 일시
 * @param createdBy          등록자 user_id (시스템 생성 시 null)
 * @param updatedAt          수정 일시
 * @param updatedBy          수정자 user_id
 */
public record AppUser(
        Long userId,
        String loginId,
        String passwordHash,
        String userName,
        UserRole role,
        UserStatus status,
        int failedLoginCount,
        OffsetDateTime lockedUntil,
        boolean mustChangePassword,
        OffsetDateTime passwordChangedAt,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt,
        Long createdBy,
        OffsetDateTime updatedAt,
        Long updatedBy) {

    /** 비밀번호 해시를 가린 문자열. (로그 출력 시 해시 노출 방지) */
    @Override
    public String toString() {
        return "AppUser[userId=" + userId
                + ", loginId=" + loginId
                + ", passwordHash=[PROTECTED]"
                + ", userName=" + userName
                + ", role=" + role
                + ", status=" + status
                + ", failedLoginCount=" + failedLoginCount
                + ", lockedUntil=" + lockedUntil
                + ", mustChangePassword=" + mustChangePassword
                + ", passwordChangedAt=" + passwordChangedAt
                + ", lastLoginAt=" + lastLoginAt
                + ", createdAt=" + createdAt
                + ", createdBy=" + createdBy
                + ", updatedAt=" + updatedAt
                + ", updatedBy=" + updatedBy + "]";
    }
}
