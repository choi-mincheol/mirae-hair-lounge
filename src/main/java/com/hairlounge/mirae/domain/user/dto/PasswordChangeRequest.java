package com.hairlounge.mirae.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 비밀번호 변경 요청. ({@code PUT /api/v1/users/me/password}, F-AUTH-05, T01-06)
 *
 * <p>작성 규칙(3종 8자 등)은 서비스에서 {@code PasswordPolicy} 로 검사해 위반 항목을 모두 알려준다.
 * 여기서는 비어 있거나 비정상적으로 긴 입력만 막는다.</p>
 *
 * <p><b>보안:</b> {@link #toString()} 은 비밀번호를 모두 가린다. (ISMS L-4)</p>
 */
public record PasswordChangeRequest(
        @NotBlank(message = "현재 비밀번호를 입력해 주세요.")
        @Size(max = 100, message = "비밀번호는 100자 이하로 입력해 주세요.")
        String currentPassword,

        @NotBlank(message = "새 비밀번호를 입력해 주세요.")
        @Size(max = 100, message = "비밀번호는 100자 이하로 입력해 주세요.")
        String newPassword,

        @NotBlank(message = "새 비밀번호 확인을 입력해 주세요.")
        @Size(max = 100, message = "비밀번호는 100자 이하로 입력해 주세요.")
        String newPasswordConfirm) {

    @Override
    public String toString() {
        return "PasswordChangeRequest[currentPassword=[PROTECTED], newPassword=[PROTECTED], newPasswordConfirm=[PROTECTED]]";
    }
}
