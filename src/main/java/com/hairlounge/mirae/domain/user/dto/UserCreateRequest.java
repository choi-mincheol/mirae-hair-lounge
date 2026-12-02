package com.hairlounge.mirae.domain.user.dto;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 사용자 등록 요청. ({@code POST /api/v1/users}, F-USER-02, T02-02)
 *
 * <p>비밀번호는 받지 않는다 — 서버가 임시 비밀번호를 만들어 응답에 1회만 준다.</p>
 *
 * @param loginId  아이디 — 영문 소문자·숫자 4~20자 (DB CHECK 와 같은 규칙)
 * @param userName 이름 1~50자
 * @param role     역할
 */
public record UserCreateRequest(
        @NotBlank(message = "아이디를 입력해 주세요.")
        @Pattern(regexp = "^[a-z0-9]{4,20}$", message = "아이디는 영문 소문자와 숫자 4~20자로 입력해 주세요.")
        String loginId,

        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(max = 50, message = "이름은 50자 이하로 입력해 주세요.")
        String userName,

        @NotNull(message = "역할을 선택해 주세요.")
        UserRole role) {
}
