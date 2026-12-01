package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.UserRole;

import java.time.OffsetDateTime;

/**
 * 사용자 등록 파라미터. ({@link UserMapper#insert}, T01-01)
 *
 * <p>record 가 아닌 일반 클래스인 이유: 등록 후 DB 가 만든 사용자 ID(IDENTITY)를 MyBatis 가
 * {@link #setUserId} 로 다시 채워 넣어야 하는데(useGeneratedKeys), record 는 값을 바꿀 수 없기 때문이다.
 * 나머지 등록 값은 생성자에서만 받아 바뀌지 않게 한다.</p>
 *
 * <p>상태(ACTIVE)·실패 횟수(0)·등록 일시 등은 DB 기본값을 쓰므로 받지 않는다.</p>
 */
public class UserInsertParam {

    private final String loginId;
    private final String passwordHash;
    private final String userName;
    private final UserRole role;
    private final boolean mustChangePassword;
    private final OffsetDateTime passwordChangedAt;
    private final Long createdBy;

    /** 등록 후 MyBatis 가 채우는 사용자 ID */
    private Long userId;

    /**
     * @param loginId            로그인 아이디 (형식 검증은 호출하는 서비스·DB CHECK 제약)
     * @param passwordHash       {@code PasswordEncoder} 로 만든 해시 — 평문을 넣지 않는다
     * @param userName           사용자 이름
     * @param role               역할
     * @param mustChangePassword 다음 로그인 시 비밀번호 변경 강제 여부 (임시 비밀번호 발급 시 true)
     * @param passwordChangedAt  비밀번호 설정 시각
     * @param createdBy          등록자 user_id (시스템 생성 시 null)
     */
    public UserInsertParam(String loginId, String passwordHash, String userName, UserRole role,
                           boolean mustChangePassword, OffsetDateTime passwordChangedAt, Long createdBy) {
        this.loginId = loginId;
        this.passwordHash = passwordHash;
        this.userName = userName;
        this.role = role;
        this.mustChangePassword = mustChangePassword;
        this.passwordChangedAt = passwordChangedAt;
        this.createdBy = createdBy;
    }

    public String getLoginId() {
        return loginId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getUserName() {
        return userName;
    }

    public UserRole getRole() {
        return role;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public OffsetDateTime getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    /** 등록 후 생성된 사용자 ID (등록 전에는 null) */
    public Long getUserId() {
        return userId;
    }

    /** MyBatis 전용 — 등록 후 생성된 사용자 ID 를 채운다. */
    public void setUserId(Long userId) {
        this.userId = userId;
    }

    /** 비밀번호 해시를 가린 문자열. (로그 출력 시 해시 노출 방지) */
    @Override
    public String toString() {
        return "UserInsertParam[loginId=" + loginId + ", passwordHash=[PROTECTED], userName=" + userName
                + ", role=" + role + ", mustChangePassword=" + mustChangePassword + ", userId=" + userId + "]";
    }
}
