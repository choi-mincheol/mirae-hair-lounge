package com.hairlounge.mirae.global.common;

import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.util.List;

/**
 * 목록 조회 기간(시작일·종료일, 둘 다 포함) 검사·확정 공통 부품. (T10-04 — 서비스 5곳의 사본을 모음, 계획 docs/11-common-parts-plan.md 3장)
 *
 * <p>두 가지 쓰임:</p>
 * <ul>
 *   <li>{@link #check} — 기간을 비워 둘 수 있는 조회 (판매·수금·재고 이력 목록, 매출 통계, 판매 CSV). 비었으면 날짜 제한 없음</li>
 *   <li>{@link #resolve} — 기간이 꼭 있어야 하는 조회 (감사 로그·접속기록 — 기본 {@link #recentDays 최근 N일},
 *       매출 통계 — 기본 {@link #thisMonth 이번 달}). 둘 다 비면 기본 기간, 하나만 있으면 400</li>
 * </ul>
 *
 * <p>오류는 모두 400 {@code INVALID_INPUT} + 항목별 사유 (화면이 그 칸 아래에 보여 준다):</p>
 * <ul>
 *   <li>시작일 &gt; 종료일 → {@code from} "시작일은 종료일보다 늦을 수 없습니다."</li>
 *   <li>최대 기간 초과 → {@code to} "조회 기간은 최대 1년입니다." (문구의 기간은 최대 기간 값에서 만든다 — 1년·3개월 등)</li>
 *   <li>({@link #resolve} 만) 하나만 입력 → 빈 쪽 {@code from}/{@code to} "시작일과 종료일을 함께 입력해 주세요."</li>
 * </ul>
 *
 * <p>최대 기간은 "시작일 + 최대 기간" 까지 허용한다 (예: 1년 — 2026-01-01 ~ 2027-01-01 까지,
 * 3개월 — 11-30 ~ 2-28(평년)·2-29(윤년) 까지, {@link LocalDate#plus} 가 말일로 맞춘다).
 * 이 클래스 밖에서 기간 오류 문구를 다시 만들지 않는다 — {@code ServerCommonPartsGuardTest} 가 검사.</p>
 *
 * @param from 시작일 (포함)
 * @param to   종료일 (포함)
 */
public record SearchPeriod(LocalDate from, LocalDate to) {

    static final String FROM_AFTER_TO = "시작일은 종료일보다 늦을 수 없습니다.";
    static final String BOTH_REQUIRED = "시작일과 종료일을 함께 입력해 주세요.";

    /**
     * 기간을 비워 둘 수 있는 조회의 검사. 시작일·종료일 중 하나라도 없으면 검사하지 않는다 (그쪽은 제한 없음).
     *
     * @param maxPeriod 허용하는 가장 긴 기간 (예: {@code Period.ofYears(1)})
     * @throws BusinessException 400 — 시작일 &gt; 종료일(from), 최대 기간 초과(to)
     */
    public static void check(LocalDate from, LocalDate to, Period maxPeriod) {
        if (from == null || to == null) {
            return;
        }
        if (from.isAfter(to)) {
            throw invalid("from", FROM_AFTER_TO);
        }
        if (to.isAfter(from.plus(maxPeriod))) {
            throw invalid("to", "조회 기간은 최대 " + label(maxPeriod) + "입니다.");
        }
    }

    /**
     * 기간이 꼭 있어야 하는 조회의 기간 확정.
     * 둘 다 비었으면 {@code defaultPeriod}, 하나만 있으면 400, 둘 다 있으면 {@link #check} 와 같은 검사.
     *
     * @param defaultPeriod 둘 다 비었을 때 쓸 기간 — {@link #recentDays} / {@link #thisMonth}
     * @throws BusinessException 400 — 하나만 입력(빈 쪽), 시작일 &gt; 종료일(from), 최대 기간 초과(to)
     */
    public static SearchPeriod resolve(LocalDate from, LocalDate to, Period maxPeriod, SearchPeriod defaultPeriod) {
        if (from == null && to == null) {
            return defaultPeriod;
        }
        if (from == null || to == null) {
            throw invalid(from == null ? "from" : "to", BOTH_REQUIRED);
        }
        check(from, to, maxPeriod);
        return new SearchPeriod(from, to);
    }

    /**
     * 오늘(한국 날짜) 포함 최근 {@code days}일 (예: 7 → 12-11 ~ 12-17). 화면의 {@code ui.recentDays} 와 같은 계산.
     *
     * @param clock 현재 시각 (테스트에서 고정 — {@link BusinessTime#today})
     */
    public static SearchPeriod recentDays(int days, Clock clock) {
        LocalDate today = BusinessTime.today(clock);
        return new SearchPeriod(today.minusDays(days - 1L), today);
    }

    /** 이번 달 1일 ~ 오늘 (한국 날짜). 매출 통계의 기본 기간 */
    public static SearchPeriod thisMonth(Clock clock) {
        LocalDate today = BusinessTime.today(clock);
        return new SearchPeriod(today.withDayOfMonth(1), today);
    }

    /** 시작일 00:00 (한국 시간) — SQL 의 {@code created_at >= 이 값} */
    public OffsetDateTime startInclusive() {
        return BusinessTime.startOf(from);
    }

    /** 종료일 다음 날 00:00 (한국 시간, 미포함) — SQL 의 {@code created_at < 이 값}. 종료일 하루 전체가 들어간다 */
    public OffsetDateTime endExclusive() {
        return BusinessTime.startOf(to.plusDays(1));
    }

    /** 최대 기간 → 문구용 "1년" / "3개월" / "30일" (섞여 있으면 "1년 6개월" 처럼 이어 붙임) */
    static String label(Period period) {
        StringBuilder text = new StringBuilder();
        if (period.getYears() > 0) {
            text.append(period.getYears()).append("년");
        }
        if (period.getMonths() > 0) {
            text.append(text.isEmpty() ? "" : " ").append(period.getMonths()).append("개월");
        }
        if (period.getDays() > 0) {
            text.append(text.isEmpty() ? "" : " ").append(period.getDays()).append("일");
        }
        return text.toString();
    }

    private static BusinessException invalid(String field, String reason) {
        return new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail(field, reason)));
    }
}
