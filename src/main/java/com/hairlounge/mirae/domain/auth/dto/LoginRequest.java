package com.hairlounge.mirae.domain.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 로그인 요청. ({@code POST /api/v1/auth/sessions}, F-AUTH-01)
 *
 * <p>길이 상한은 비정상적으로 긴 입력(서버 부하 유발)을 막기 위함이다. 아이디 형식(영문 소문자·숫자)은 검사하지 않는다 —
 * 형식이 틀린 아이디도 "아이디 또는 비밀번호가 올바르지 않습니다"로 똑같이 응답해야 계정 존재 여부가 드러나지 않는다.</p>
 *
 * <p><b>보안:</b> {@link #toString()} 은 비밀번호를 가린다. (요청 객체가 로그에 찍혀도 노출되지 않게, ISMS L-4)</p>
 *
 * @param loginId  아이디
 * @param password 비밀번호 (평문 — 서버에서 BCrypt 해시와 비교만 하고 저장·로그하지 않음)
 */
public record LoginRequest(
        @NotBlank(message = "아이디를 입력해 주세요.")
        @Size(max = 50, message = "아이디는 50자 이하로 입력해 주세요.")
        String loginId,

        @NotBlank(message = "비밀번호를 입력해 주세요.")
        @Size(max = 100, message = "비밀번호는 100자 이하로 입력해 주세요.")
        String password) {

    @Override
    public String toString() {
        return "LoginRequest[loginId=" + loginId + ", password=[PROTECTED]]";
    }
}
