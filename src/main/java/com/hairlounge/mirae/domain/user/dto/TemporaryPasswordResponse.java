package com.hairlounge.mirae.domain.user.dto;

/**
 * 비밀번호 초기화 결과 — 임시 비밀번호를 단 한 번만 보여 준다. (F-USER-05, T02-02)
 *
 * <p><b>보안:</b> {@link #toString()} 은 임시 비밀번호를 가린다.</p>
 */
public record TemporaryPasswordResponse(String temporaryPassword) {

    @Override
    public String toString() {
        return "TemporaryPasswordResponse[temporaryPassword=[PROTECTED]]";
    }
}
