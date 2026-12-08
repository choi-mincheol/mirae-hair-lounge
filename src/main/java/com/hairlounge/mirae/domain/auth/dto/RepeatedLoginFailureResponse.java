package com.hairlounge.mirae.domain.auth.dto;

import com.hairlounge.mirae.global.util.Masking;

import java.time.OffsetDateTime;

/**
 * 반복 실패 계정 한 줄 — 기간 안 로그인 실패가 잠금 기준 이상인 입력 아이디 (T08-02b, ISMS L-5 점검).
 * Mapper 가 원문 아이디로 채우고, 서비스가 등록되지 않은 아이디를 가린 새 값으로 바꿔 응답한다 ({@link #masked()}).
 *
 * @param loginId       입력된 아이디 (응답에서는 등록된 계정만 원문)
 * @param registered    등록된 계정의 시도인지
 * @param failCount     실패 횟수
 * @param ipCount       실패가 온 IP 수
 * @param firstFailedAt 처음 실패 시각
 * @param lastFailedAt  마지막 실패 시각
 * @param locked        그 기간에 계정 잠금이 있었는지
 */
public record RepeatedLoginFailureResponse(String loginId, boolean registered, long failCount, long ipCount,
                                           OffsetDateTime firstFailedAt, OffsetDateTime lastFailedAt, boolean locked) {

    /** 등록되지 않은 아이디(비밀번호일 수 있음)는 가린 값으로 */
    public RepeatedLoginFailureResponse masked() {
        return registered ? this
                : new RepeatedLoginFailureResponse(Masking.loginId(loginId), false, failCount, ipCount, firstFailedAt, lastFailedAt, locked);
    }

    /** 로그에는 아이디를 항상 가린다 (ISMS L-4) */
    @Override
    public String toString() {
        return "RepeatedLoginFailureResponse[loginId=" + Masking.loginId(loginId) + ", registered=" + registered
                + ", failCount=" + failCount + ", ipCount=" + ipCount + ", lastFailedAt=" + lastFailedAt + ", locked=" + locked + "]";
    }
}
