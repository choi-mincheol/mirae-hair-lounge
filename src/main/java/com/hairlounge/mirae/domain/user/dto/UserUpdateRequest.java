package com.hairlounge.mirae.domain.user.dto;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 사용자 수정 요청 — 부분 수정({@code PATCH /api/v1/users/{userId}}). 보내지 않은(null) 항목은 바꾸지 않는다. (F-USER-03·04, T02-02)
 *
 * @param userName 이름 1~50자 (공백만은 불가)
 * @param role     역할
 * @param status   상태 — {@code ACTIVE}(잠금 해제·재활성) 또는 {@code DISABLED}(비활성)만. {@code LOCKED} 는 로그인 실패로만 생긴다
 */
public record UserUpdateRequest(
        @Size(min = 1, max = 50, message = "이름은 1~50자로 입력해 주세요.")
        @Pattern(regexp = ".*\\S.*", message = "이름을 입력해 주세요.")
        String userName,

        UserRole role,

        UserStatus status) {

    /** 바꿀 항목이 하나도 없는지 */
    public boolean isEmpty() {
        return userName == null && role == null && status == null;
    }
}
