package com.hairlounge.mirae.global.common;

import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SearchPeriod} 단위 테스트. (T10-04 — 조회 기간 검사·확정 공통 부품)
 *
 * <p>문구·필드는 T10-04 전 서비스 사본과 글자까지 같아야 한다 (화면이 그 칸 아래에 그대로 보여 준다).</p>
 */
class SearchPeriodTest {

    private static final Period ONE_YEAR = Period.ofYears(1);
    private static final Period THREE_MONTHS = Period.ofMonths(3);

    /** UTC 2026-12-16 15:30 = 한국 2026-12-17 00:30 — "오늘" 이 한국 날짜로 계산되는지 보려고 날짜가 바뀌는 시각을 고름 */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-16T15:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    @Test
    @DisplayName("check: 시작일·종료일 중 하나라도 비면 검사하지 않는다 (그쪽은 제한 없음)")
    void checkSkipsWhenEitherIsEmpty() {
        assertThatCode(() -> SearchPeriod.check(null, null, ONE_YEAR)).doesNotThrowAnyException();
        assertThatCode(() -> SearchPeriod.check(LocalDate.of(2020, 1, 1), null, ONE_YEAR)).doesNotThrowAnyException();
        assertThatCode(() -> SearchPeriod.check(null, LocalDate.of(2030, 1, 1), ONE_YEAR)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("check: 같은 날·정확히 1년(2026-01-01 ~ 2027-01-01)은 통과, 하루라도 넘으면 400 to '조회 기간은 최대 1년입니다.'")
    void checkMaxOneYear() {
        assertThatCode(() -> SearchPeriod.check(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 3), ONE_YEAR))
                .doesNotThrowAnyException();
        assertThatCode(() -> SearchPeriod.check(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), ONE_YEAR))
                .doesNotThrowAnyException();
        expectInvalid(() -> SearchPeriod.check(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 2), ONE_YEAR),
                "to", "조회 기간은 최대 1년입니다.");
    }

    @Test
    @DisplayName("check: 시작일 > 종료일이면 400 from '시작일은 종료일보다 늦을 수 없습니다.' (기간 초과보다 먼저)")
    void checkFromAfterTo() {
        expectInvalid(() -> SearchPeriod.check(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 2), ONE_YEAR),
                "from", "시작일은 종료일보다 늦을 수 없습니다.");
        expectInvalid(() -> SearchPeriod.check(LocalDate.of(2030, 1, 1), LocalDate.of(2020, 1, 1), ONE_YEAR),
                "from", "시작일은 종료일보다 늦을 수 없습니다.");
    }

    @Test
    @DisplayName("check: 3개월은 월말을 맞춘다 — 11-30 ~ 2-28(평년)·2-29(윤년)까지 통과, 다음 날은 400 '…최대 3개월입니다.'")
    void checkThreeMonthsMonthEnd() {
        assertThatCode(() -> SearchPeriod.check(LocalDate.of(2026, 11, 30), LocalDate.of(2027, 2, 28), THREE_MONTHS))
                .doesNotThrowAnyException();
        expectInvalid(() -> SearchPeriod.check(LocalDate.of(2026, 11, 30), LocalDate.of(2027, 3, 1), THREE_MONTHS),
                "to", "조회 기간은 최대 3개월입니다.");
        assertThatCode(() -> SearchPeriod.check(LocalDate.of(2027, 11, 30), LocalDate.of(2028, 2, 29), THREE_MONTHS))
                .doesNotThrowAnyException();
        expectInvalid(() -> SearchPeriod.check(LocalDate.of(2027, 11, 30), LocalDate.of(2028, 3, 1), THREE_MONTHS),
                "to", "조회 기간은 최대 3개월입니다.");
    }

    @Test
    @DisplayName("resolve: 둘 다 비면 기본 기간 — 최근 7일·30일(오늘 포함, 한국 날짜), 이번 달 1일 ~ 오늘")
    void resolveDefaultPeriod() {
        assertThat(SearchPeriod.resolve(null, null, THREE_MONTHS, SearchPeriod.recentDays(7, CLOCK)))
                .isEqualTo(new SearchPeriod(LocalDate.of(2026, 12, 11), TODAY));
        assertThat(SearchPeriod.resolve(null, null, THREE_MONTHS, SearchPeriod.recentDays(30, CLOCK)))
                .isEqualTo(new SearchPeriod(LocalDate.of(2026, 11, 18), TODAY));
        assertThat(SearchPeriod.resolve(null, null, ONE_YEAR, SearchPeriod.thisMonth(CLOCK)))
                .isEqualTo(new SearchPeriod(LocalDate.of(2026, 12, 1), TODAY));
    }

    @Test
    @DisplayName("resolve: 하나만 입력하면 400 — 비어 있는 쪽 필드에 '시작일과 종료일을 함께 입력해 주세요.'")
    void resolveRequiresBoth() {
        SearchPeriod fallback = SearchPeriod.recentDays(7, CLOCK);
        expectInvalid(() -> SearchPeriod.resolve(null, TODAY, THREE_MONTHS, fallback),
                "from", "시작일과 종료일을 함께 입력해 주세요.");
        expectInvalid(() -> SearchPeriod.resolve(TODAY, null, THREE_MONTHS, fallback),
                "to", "시작일과 종료일을 함께 입력해 주세요.");
    }

    @Test
    @DisplayName("resolve: 둘 다 있으면 check 와 같은 검사 후 입력한 기간 그대로 (기본 기간 무시)")
    void resolveGivenPeriod() {
        SearchPeriod fallback = SearchPeriod.recentDays(7, CLOCK);
        assertThat(SearchPeriod.resolve(LocalDate.of(2026, 9, 17), TODAY, THREE_MONTHS, fallback))
                .isEqualTo(new SearchPeriod(LocalDate.of(2026, 9, 17), TODAY));
        expectInvalid(() -> SearchPeriod.resolve(TODAY, LocalDate.of(2026, 12, 16), THREE_MONTHS, fallback),
                "from", "시작일은 종료일보다 늦을 수 없습니다.");
        expectInvalid(() -> SearchPeriod.resolve(LocalDate.of(2026, 9, 16), TODAY, THREE_MONTHS, fallback),
                "to", "조회 기간은 최대 3개월입니다.");
    }

    @Test
    @DisplayName("시각 범위: 시작일 00:00(+09:00) 포함 ~ 종료일 다음 날 00:00(+09:00) 미포함 — 종료일 하루 전체가 들어간다")
    void timeRange() {
        SearchPeriod period = new SearchPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertThat(period.startInclusive()).isEqualTo(OffsetDateTime.parse("2026-12-01T00:00:00+09:00"));
        assertThat(period.endExclusive()).isEqualTo(OffsetDateTime.parse("2027-01-01T00:00:00+09:00"));
    }

    @Test
    @DisplayName("문구의 기간 이름: 1년·3개월·30일, 섞이면 '1년 6개월'")
    void label() {
        assertThat(SearchPeriod.label(Period.ofYears(1))).isEqualTo("1년");
        assertThat(SearchPeriod.label(Period.ofMonths(3))).isEqualTo("3개월");
        assertThat(SearchPeriod.label(Period.ofDays(30))).isEqualTo("30일");
        assertThat(SearchPeriod.label(Period.of(1, 6, 0))).isEqualTo("1년 6개월");
    }

    private static void expectInvalid(ThrowingCallable call, String field, String reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
            assertThat(e.getErrors()).containsExactly(new FieldErrorDetail(field, reason));
        });
    }
}
