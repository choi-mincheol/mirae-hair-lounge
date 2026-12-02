package com.hairlounge.mirae.domain.user.dto;

/**
 * 사용자 등록 결과 — 임시 비밀번호는 이 응답에서 단 한 번만 보여 준다. (F-USER-02, T02-02)
 *
 * <p><b>보안:</b> {@link #toString()} 은 임시 비밀번호를 가린다 (로그 노출 방지, ISMS L-4).</p>
 */
public record UserCreateResponse(long userId, String loginId, String temporaryPassword) {

    @Override
    public String toString() {
        return "UserCreateResponse[userId=" + userId + ", loginId=" + loginId + ", temporaryPassword=[PROTECTED]]";
    }
}
