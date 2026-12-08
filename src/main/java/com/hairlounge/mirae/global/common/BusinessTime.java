package com.hairlounge.mirae.global.common;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 업무 날짜 기준 시간대 (한국 시간) 도우미. (T06-01 — T05-03 의 재고 이력 조회에서 공통으로 옮김)
 *
 * <p>DB 는 시각을 UTC 로 저장하지만, 사용자가 고르고 보는 "날짜"(판매일·조회 기간)는 한국 날짜다.
 * 서버 PC 의 시간대 설정과 무관하게 같은 결과가 나오도록 날짜 계산은 항상 이 시간대로 한다.</p>
 *
 * <p>현재 시각은 반드시 {@link Clock} 빈을 받아 계산한다 (테스트에서 고정 시계 사용 — {@code now()} 직접 호출 금지).</p>
 */
public final class BusinessTime {

    /** 업무 날짜 기준 시간대 */
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private BusinessTime() {
    }

    /** 지금의 한국 날짜 (예: UTC 2026-12-07 15:30 → 2026-12-08) */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    /** 그 날짜의 00:00 (한국 시간). null 이면 null — 기간 조회의 시작·끝(다음 날 00:00, 미포함) 계산에 쓴다 */
    public static OffsetDateTime startOf(LocalDate date) {
        return date == null ? null : date.atStartOfDay(ZONE).toOffsetDateTime();
    }
}
