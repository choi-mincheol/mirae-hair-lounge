package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.receivable.domain.ReceivableSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceivableResponse;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 미수금 집계 SQL 테스트 (T09-01 — docs/menus/M08-receivable.md 2장 계산 규칙).
 *
 * <p>잔액 = 기준일까지의 확정 판매 합계 - 기준일까지의 수금 합계. 임시 저장·취소 판매, 삭제된 수금은 넣지 않는다.
 * 공유 DB 라 테스트마다 <b>고유 상호</b>로 거래처를 만들고 그 상호로만 검색한다 (S-033). 각 테스트는 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class ReceivableMapperTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 9);
    private static final Sort<ReceivableSortColumn> OUTSTANDING_DESC = new Sort<>(ReceivableSortColumn.OUTSTANDING, SortDirection.DESC);

    @Autowired
    private ReceivableMapper receivableMapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("계산: 확정 판매만 더하고(임시 저장·취소 제외) 삭제되지 않은 수금을 뺀다 — 최근 수금일·거래 상태 포함")
    void balanceRules() {
        String name = uniqueName();
        long c = newCustomer(name, "ACTIVE");
        order(c, "2026-12-01", "CONFIRMED", 100000);
        order(c, "2026-12-02", "CONFIRMED", 50000);
        order(c, "2026-12-03", "DRAFT", 70000);
        order(c, "2026-12-04", "CANCELED", 30000);
        receipt(c, "2026-12-05", 40000, false);
        receipt(c, "2026-12-07", 20000, false);
        receipt(c, "2026-12-08", 99000, true);

        ReceivableResponse row = only(name, true);
        assertThat(row.customerId()).isEqualTo(c);
        assertThat(row.status()).isEqualTo(CustomerStatus.ACTIVE);
        assertThat(row.salesTotal()).isEqualByComparingTo("150000");
        assertThat(row.receiptTotal()).isEqualByComparingTo("60000");
        assertThat(row.outstanding()).isEqualByComparingTo("90000");
        assertThat(row.lastReceiptDate()).isEqualTo(LocalDate.of(2026, 12, 7));
    }

    @Test
    @DisplayName("기준일: 판매일·수금일이 기준일 이하인 것만 (기준일 당일 포함, 다음 날 제외)")
    void asOfBoundary() {
        String name = uniqueName();
        long c = newCustomer(name, "ACTIVE");
        order(c, "2026-12-09", "CONFIRMED", 10000);
        order(c, "2026-12-10", "CONFIRMED", 5000);
        receipt(c, "2026-12-09", 3000, false);
        receipt(c, "2026-12-10", 1000, false);

        ReceivableResponse onDay = only(name, true);
        assertThat(onDay.salesTotal()).isEqualByComparingTo("10000");
        assertThat(onDay.receiptTotal()).isEqualByComparingTo("3000");
        assertThat(onDay.lastReceiptDate()).isEqualTo(AS_OF);

        List<ReceivableResponse> dayBefore = receivableMapper.search(
                new ReceivableSearchCondition(AS_OF.minusDays(1), LikePattern.escape(name), false), OUTSTANDING_DESC, 10, 0);
        assertThat(dayBefore).isEmpty(); // 기준일 전에는 판매도 수금도 없어 목록에 나오지 않는다
    }

    @Test
    @DisplayName("선수금: 판매보다 많이 받으면 잔액이 음수, 판매 없이 수금만 있는 거래처도 나온다 / 거래중지 거래처도 나온다")
    void prepaymentAndInactive() {
        String name = uniqueName();
        long prepaid = newCustomer(name + " 선수", "INACTIVE");
        order(prepaid, "2026-12-01", "CONFIRMED", 10000);
        receipt(prepaid, "2026-12-02", 25000, false);
        long receiptOnly = newCustomer(name + " 수금만", "ACTIVE");
        receipt(receiptOnly, "2026-12-03", 5000, false);

        List<ReceivableResponse> rows = search(name, true, OUTSTANDING_DESC);
        assertThat(rows).extracting(ReceivableResponse::customerId).containsExactly(receiptOnly, prepaid);
        assertThat(rows.get(0).outstanding()).isEqualByComparingTo("-5000");
        assertThat(rows.get(0).salesTotal()).isEqualByComparingTo("0");
        assertThat(rows.get(1).outstanding()).isEqualByComparingTo("-15000");
        assertThat(rows.get(1).status()).isEqualTo(CustomerStatus.INACTIVE);
    }

    @Test
    @DisplayName("대상 거래처: 판매·수금이 전혀 없는 거래처는 빠지고, '잔액 있는 거래처만'이면 잔액 0 인 거래처도 빠진다 / 합계는 조건 전체")
    void onlyOutstandingAndTotals() {
        String name = uniqueName();
        newCustomer(name + " 거래없음", "ACTIVE");
        long settled = newCustomer(name + " 정산끝", "ACTIVE");
        order(settled, "2026-12-01", "CONFIRMED", 20000);
        receipt(settled, "2026-12-02", 20000, false);
        long owing = newCustomer(name + " 외상", "ACTIVE");
        order(owing, "2026-12-01", "CONFIRMED", 70000);
        long draftOnly = newCustomer(name + " 임시만", "ACTIVE");
        order(draftOnly, "2026-12-01", "DRAFT", 9000);

        assertThat(search(name, false, OUTSTANDING_DESC)).extracting(ReceivableResponse::customerId).containsExactly(owing, settled);
        assertThat(search(name, true, OUTSTANDING_DESC)).extracting(ReceivableResponse::customerId).containsExactly(owing);
        assertThat(receivableMapper.count(condition(name, false))).isEqualTo(2);
        assertThat(receivableMapper.count(condition(name, true))).isEqualTo(1);

        ReceivableTotals all = receivableMapper.totals(condition(name, false));
        assertThat(all.salesTotal()).isEqualByComparingTo("90000");
        assertThat(all.receiptTotal()).isEqualByComparingTo("20000");
        assertThat(all.outstandingTotal()).isEqualByComparingTo("70000");

        ReceivableTotals none = receivableMapper.totals(condition(name + "없는이름", false));
        assertThat(none.salesTotal()).isEqualByComparingTo("0");
        assertThat(none.outstandingTotal()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("정렬: 판매 합계·상호·최근 수금일(수금 없는 거래처는 방향과 상관없이 맨 뒤) / 검색어는 거래처 코드로도 찾는다")
    void sortAndKeyword() {
        String name = uniqueName();
        long a = newCustomer(name + " 가", "ACTIVE");
        order(a, "2026-12-01", "CONFIRMED", 30000);
        receipt(a, "2026-12-08", 1000, false);
        long b = newCustomer(name + " 나", "ACTIVE");
        order(b, "2026-12-01", "CONFIRMED", 50000);
        long c = newCustomer(name + " 다", "ACTIVE");
        order(c, "2026-12-01", "CONFIRMED", 10000);
        receipt(c, "2026-12-02", 1000, false);

        assertThat(search(name, true, new Sort<>(ReceivableSortColumn.SALES_TOTAL, SortDirection.DESC)))
                .extracting(ReceivableResponse::customerId).containsExactly(b, a, c);
        assertThat(search(name, true, new Sort<>(ReceivableSortColumn.SALON_NAME, SortDirection.ASC)))
                .extracting(ReceivableResponse::customerId).containsExactly(a, b, c);
        assertThat(search(name, true, new Sort<>(ReceivableSortColumn.LAST_RECEIPT_DATE, SortDirection.DESC)))
                .extracting(ReceivableResponse::customerId).containsExactly(a, c, b);
        assertThat(search(name, true, new Sort<>(ReceivableSortColumn.LAST_RECEIPT_DATE, SortDirection.ASC)))
                .extracting(ReceivableResponse::customerId).containsExactly(c, a, b);

        String code = jdbc.queryForObject("SELECT customer_code FROM customer WHERE customer_id = ?", String.class, b);
        assertThat(receivableMapper.search(new ReceivableSearchCondition(AS_OF, LikePattern.escape(code), true), OUTSTANDING_DESC, 10, 0))
                .extracting(ReceivableResponse::customerId).containsExactly(b);
        assertThat(receivableMapper.search(new ReceivableSearchCondition(AS_OF, LikePattern.escape(name), true), OUTSTANDING_DESC, 1, 1))
                .extracting(ReceivableResponse::customerId).containsExactly(a);
    }

    // ===== 도우미 =====

    private ReceivableResponse only(String name, boolean onlyOutstanding) {
        List<ReceivableResponse> rows = search(name, onlyOutstanding, OUTSTANDING_DESC);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private List<ReceivableResponse> search(String name, boolean onlyOutstanding, Sort<ReceivableSortColumn> sort) {
        return receivableMapper.search(condition(name, onlyOutstanding), sort, 100, 0);
    }

    private static ReceivableSearchCondition condition(String name, boolean onlyOutstanding) {
        return new ReceivableSearchCondition(AS_OF, LikePattern.escape(name), onlyOutstanding);
    }

    /** 판매 한 건 — 확정·취소는 필요한 일시·사유를 채운다 (공급가액 = 합계, 세액 0 으로 단순화) */
    private void order(long customerId, String date, String status, int total) {
        jdbc.update("INSERT INTO sales_order (order_no, customer_id, order_date, status, total_amount, supply_amount, vat_amount, "
                        + "confirmed_at, canceled_at, cancel_reason) VALUES (?, ?, ?::date, ?, ?, ?, 0, "
                        + "CASE WHEN ? <> 'DRAFT' THEN now() END, CASE WHEN ? = 'CANCELED' THEN now() END, "
                        + "CASE WHEN ? = 'CANCELED' THEN '테스트 취소' END)",
                "SO-21991231-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)), customerId, date, status, total, total,
                status, status, status);
    }

    private void receipt(long customerId, String date, int amount, boolean deleted) {
        jdbc.update("INSERT INTO receipt (customer_id, receipt_date, amount, method, is_deleted, deleted_at) "
                + "VALUES (?, ?::date, ?, 'CASH', ?, CASE WHEN ? THEN now() END)", customerId, date, amount, deleted, deleted);
    }

    private long newCustomer(String salonName, String status) {
        return jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name, status) VALUES (?, ?, ?) RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)), salonName, status);
    }

    /** 다른 테스트와 겹치지 않는 상호 */
    private static String uniqueName() {
        return "미수매퍼" + UUID.randomUUID().toString().substring(0, 8);
    }
}
