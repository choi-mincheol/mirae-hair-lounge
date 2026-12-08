package com.hairlounge.mirae.domain.auth.mapper;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.global.util.Masking;

import java.time.OffsetDateTime;

/**
 * 접속기록 조회 행 (Mapper 결과, 아이디 원문) — T08-02b. 서비스가 응답으로 바꾸면서 없는 계정 시도의 아이디를 가린다.
 *
 * @param userId   사용자 ID — 없는 아이디로 시도했으면 null
 * @param userName 사용자의 지금 이름 (없으면 null)
 */
public record LoginHistoryRow(long historyId, OffsetDateTime createdAt, Long userId, String loginId, String userName,
                              LoginEventType eventType, LoginFailReason failReason, String clientIp, String userAgent) {

    /** 아이디 원문(비밀번호일 수 있음)을 로그에 남기지 않는다 (ISMS L-4) */
    @Override
    public String toString() {
        return "LoginHistoryRow[historyId=" + historyId + ", createdAt=" + createdAt + ", userId=" + userId
                + ", loginId=" + Masking.loginId(loginId) + ", eventType=" + eventType + ", failReason=" + failReason
                + ", clientIp=" + clientIp + "]";
    }
}
