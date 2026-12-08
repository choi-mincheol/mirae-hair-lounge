package com.hairlounge.mirae.domain.auth.mapper;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;

import java.time.OffsetDateTime;

/**
 * 접속기록 조회 조건 (Mapper 전달용) — T08-02b. 서비스가 정리한 값만 담는다. 기간은 항상 있다.
 *
 * @param fromInclusive 시작 시각 (포함 — 시작일 00:00 한국 시간)
 * @param toExclusive   끝 시각 (미포함 — 종료일 다음 날 00:00 한국 시간)
 * @param loginId       입력된 아이디와 정확히 일치 (없으면 null)
 * @param eventType     이벤트 (없으면 null)
 * @param clientIp      접속 IP 와 정확히 일치 (없으면 null)
 */
public record LoginHistorySearchCondition(OffsetDateTime fromInclusive, OffsetDateTime toExclusive, String loginId,
                                          LoginEventType eventType, String clientIp) {

    /** 아이디는 비밀번호를 잘못 넣은 값일 수 있어 로그에 원문을 남기지 않는다 (ISMS L-4) */
    @Override
    public String toString() {
        return "LoginHistorySearchCondition[fromInclusive=" + fromInclusive + ", toExclusive=" + toExclusive
                + ", loginId=" + (loginId == null ? null : "****") + ", eventType=" + eventType + ", clientIp=" + clientIp + "]";
    }
}
