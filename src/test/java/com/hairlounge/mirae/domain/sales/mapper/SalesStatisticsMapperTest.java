package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.dto.SalesStatisticsResponse;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 매출 집계 SQL 테스트 — T07-01 대시보드 요약·일별·상품별·거래처별, T09-03 재구매 후보 ({@link SalesStatisticsMapper}).
 *
 * <p>공유 DB 라 다른 테스트가 남긴 판매와 섞이지 않도록 <b>2091년</b> 판매일만 쓴다 (실제 판매일 범위 밖). 임시 저장 수는
 * 날짜 무관 전체라 "넣기 전 대비 증가분" 으로 확인한다. 각 테스트는 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class SalesStatisticsMapperTest {

    @Autowired
    private SalesStatisticsMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("요약: 오늘·이번 달(1일~오늘)·전월 같은 기간(3/31 → 2/1~2/28)을 확정 판매만 합산 — 임시 저장·취소·기간 밖 제외, 임시 저장 수는 전체에서 +1")
    void summary() {
        LocalDate today = LocalDate.of(2091, 3, 31);
        // 같은 트랜잭션에서 같은 파라미터로 다시 부르면 MyBatis 1차 캐시가 이전 결과를 돌려준다 → 다른 날짜로 '넣기 전' 임시 저장 수를 읽는다
        long draftBefore = mapper.summary(LocalDate.of(2091, 12, 31), LocalDate.of(2091, 12, 1), LocalDate.of(2091, 11, 1),
                LocalDate.of(2091, 11, 30)).draftCount();
        long c = newCustomer("요약");
        order(c, "2091-03-31", "CONFIRMED", 11000);
        order(c, "2091-03-05", "CONFIRMED", 22000);
        order(c, "2091-03-31", "DRAFT", 99000);       // 매출 아님, 임시 저장 수 +1
        order(c, "2091-03-31", "CANCELED", 55000);    // 매출 아님
        order(c, "2091-02-28", "CONFIRMED", 33000);   // 전월 같은 기간 (2월 말일까지)
        order(c, "2091-02-01", "CONFIRMED", 1100);
        order(c, "2091-01-31", "CONFIRMED", 77000);   // 기간 밖

        SalesSummaryRow row = mapper.summary(today, today.withDayOfMonth(1), LocalDate.of(2091, 2, 1), LocalDate.of(2091, 2, 28));

        assertThat(row.baseDate()).isEqualTo(today);
        assertThat(row.todaySales()).isEqualByComparingTo("11000");
        assertThat(row.todayCount()).isEqualTo(1);
        assertThat(row.monthSales()).isEqualByComparingTo("33000");
        assertThat(row.monthCount()).isEqualTo(2);
        assertThat(row.prevMonthSameDaySales()).isEqualByComparingTo("34100");
        assertThat(row.prevMonthSameDayCount()).isEqualTo(2);
        assertThat(row.draftCount()).isEqualTo(draftBefore + 1);
    }

    @Test
    @DisplayName("요약: 확정 판매가 하나도 없으면 매출 0·건수 0 (null 아님)")
    void summaryEmpty() {
        LocalDate today = LocalDate.of(2091, 9, 15);
        SalesSummaryRow row = mapper.summary(today, today.withDayOfMonth(1), LocalDate.of(2091, 8, 1), LocalDate.of(2091, 8, 15));

        assertThat(row.todaySales()).isEqualByComparingTo("0");
        assertThat(row.monthSales()).isEqualByComparingTo("0");
        assertThat(row.prevMonthSameDaySales()).isEqualByComparingTo("0");
        assertThat(row.todayCount()).isZero();
        assertThat(row.monthCount()).isZero();
    }

    @Test
    @DisplayName("일별: 기간의 모든 날이 날짜 순으로 나오고 판매 없는 날은 0 — 확정만 합산(같은 날 2건 합침), 라벨 없음")
    void daily() {
        long c = newCustomer("일별");
        order(c, "2091-05-02", "CONFIRMED", 11000);
        order(c, "2091-05-02", "CONFIRMED", 22000);
        order(c, "2091-05-03", "DRAFT", 5500);
        order(c, "2091-05-04", "CANCELED", 5500);
        order(c, "2091-05-06", "CONFIRMED", 1100);    // 기간 밖

        List<SalesStatisticsResponse> rows = mapper.daily(LocalDate.of(2091, 5, 1), LocalDate.of(2091, 5, 5));

        assertThat(rows).extracting(SalesStatisticsResponse::key)
                .containsExactly("2091-05-01", "2091-05-02", "2091-05-03", "2091-05-04", "2091-05-05");
        assertThat(rows).extracting(r -> r.amount().intValue(), SalesStatisticsResponse::count)
                .containsExactly(tuple(0, 0L), tuple(33000, 2L), tuple(0, 0L), tuple(0, 0L), tuple(0, 0L));
        assertThat(rows).extracting(SalesStatisticsResponse::label).containsOnlyNulls();
    }

    @Test
    @DisplayName("일별: 하루 기간은 한 줄")
    void dailySingleDay() {
        assertThat(mapper.daily(LocalDate.of(2091, 5, 1), LocalDate.of(2091, 5, 1))).hasSize(1);
    }

    @Test
    @DisplayName("상품별: 옵션을 합쳐 상품 단위로 매출 큰 순, 건수는 그 상품이 들어간 판매 수 — 임시 저장·취소 제외, limit 만큼만")
    void byProduct() {
        long c = newCustomer("상품별");
        long[] a = newProduct("PA", 2);   // 옵션 2개 상품
        long[] b = newProduct("PB", 1);
        long o1 = order(c, "2091-06-10", "CONFIRMED", 33000);
        item(o1, 1, a[0], 2, 5000);       // A 옵션1 10,000
        item(o1, 2, a[1], 1, 3000);       // A 옵션2 3,000 → A 13,000
        item(o1, 3, b[0], 4, 5000);       // B 20,000
        long o2 = order(c, "2091-06-11", "CONFIRMED", 11000);
        item(o2, 1, a[0], 2, 5500);       // A 11,000 → A 합계 24,000, 판매 2건
        long draft = order(c, "2091-06-12", "DRAFT", 99000);
        item(draft, 1, b[0], 99, 1000);   // 제외
        long canceled = order(c, "2091-06-12", "CANCELED", 55000);
        item(canceled, 1, b[0], 50, 1000); // 제외

        List<SalesStatisticsResponse> rows = mapper.byProduct(LocalDate.of(2091, 6, 1), LocalDate.of(2091, 6, 30), 5);

        assertThat(rows).extracting(SalesStatisticsResponse::label, r -> r.amount().intValue(), SalesStatisticsResponse::count)
                .containsExactly(tuple("상품PA", 24000, 2L), tuple("상품PB", 20000, 1L));
        assertThat(rows.getFirst().key()).startsWith("PA");
        assertThat(mapper.byProduct(LocalDate.of(2091, 6, 1), LocalDate.of(2091, 6, 30), 1)).hasSize(1);
        assertThat(mapper.byProduct(LocalDate.of(2091, 7, 1), LocalDate.of(2091, 7, 31), 5)).isEmpty();
    }

    @Test
    @DisplayName("거래처별: 확정 판매 합계 큰 순, 건수 = 확정 판매 수, 키는 거래처 코드·라벨은 상호 — limit 만큼만")
    void byCustomer() {
        long small = newCustomer("작은");
        long big = newCustomer("큰");
        order(small, "2091-08-01", "CONFIRMED", 11000);
        order(big, "2091-08-02", "CONFIRMED", 22000);
        order(big, "2091-08-03", "CONFIRMED", 11000);
        order(small, "2091-08-04", "DRAFT", 990000);
        order(small, "2091-08-05", "CANCELED", 990000);

        List<SalesStatisticsResponse> rows = mapper.byCustomer(LocalDate.of(2091, 8, 1), LocalDate.of(2091, 8, 31), 5);

        assertThat(rows).extracting(r -> r.label().substring(0, 2), r -> r.amount().intValue(), SalesStatisticsResponse::count)
                .containsExactly(tuple("큰통", 33000, 2L), tuple("작은", 11000, 1L));
        assertThat(rows.getFirst().key()).startsWith("C-");
        assertThat(mapper.byCustomer(LocalDate.of(2091, 8, 1), LocalDate.of(2091, 8, 31), 1)).hasSize(1);
    }

    // ===== 재구매 알림 (T09-03) =====

    @Test
    @DisplayName("재구매 후보: 기간(6개월) 안 확정 판매의 구매일(같은 날 1회)로 평균 간격·예상일 — 예상일 ≤ until(경계 포함)만, 예상일 순, 반올림, 기간 시작일 포함 "
            + "/ 1회·기간 밖·취소·거래중지·삭제 제외, 마지막 구매 뒤 임시 저장·확정(미래 판매일)이 있으면 제외, 그 전의 오래된 임시 저장은 무관")
    void repurchaseCandidates() {
        LocalDate today = LocalDate.of(2091, 6, 30);
        LocalDate from = today.minusMonths(6);           // 2090-12-30
        LocalDate until = today.plusDays(7);             // 2091-07-07
        List<Long> mine = new ArrayList<>();

        long regular = add(mine, newCustomer("정기"));    // 6/1, 6/15(두 건 → 하루) → 14일, 예상 6/29 (1일 지남)
        order(regular, "2091-06-01", "CONFIRMED", 11000);
        order(regular, "2091-06-15", "CONFIRMED", 11000);
        order(regular, "2091-06-15", "CONFIRMED", 22000);
        jdbc.update("UPDATE customer SET salon_tel = '0311234567' WHERE customer_id = ?", regular);
        long edge = add(mine, newCustomer("경계"));       // 6/23, 6/30 → 7일, 예상 7/7 = until → 포함
        order(edge, "2091-06-23", "CONFIRMED", 11000);
        order(edge, "2091-06-30", "CONFIRMED", 11000);
        long over = add(mine, newCustomer("넘침"));       // 6/22, 6/30 → 8일, 예상 7/8 → 제외
        order(over, "2091-06-22", "CONFIRMED", 11000);
        order(over, "2091-06-30", "CONFIRMED", 11000);
        long round = add(mine, newCustomer("반올림"));    // 6/1, 6/4, 6/8 → 7 ÷ 2 = 3.5 → 4일, 예상 6/12
        order(round, "2091-06-01", "CONFIRMED", 11000);
        order(round, "2091-06-04", "CONFIRMED", 11000);
        order(round, "2091-06-08", "CONFIRMED", 11000);
        long fromEdge = add(mine, newCustomer("시작일"));  // 2090-12-30(기간 시작일 포함), 2091-03-30 → 90일, 예상 6/28
        order(fromEdge, "2090-12-30", "CONFIRMED", 11000);
        order(fromEdge, "2091-03-30", "CONFIRMED", 11000);
        long outside = add(mine, newCustomer("기간밖"));   // 2090-12-29 는 기간 밖 → 기간 안 1회 → 제외
        order(outside, "2090-12-29", "CONFIRMED", 11000);
        order(outside, "2091-06-20", "CONFIRMED", 11000);
        long once = add(mine, newCustomer("한번"));
        order(once, "2091-06-01", "CONFIRMED", 11000);
        long canceled = add(mine, newCustomer("취소"));    // 5/1, 5/15 + 취소 5/25(구매 아님·막지도 않음) + 오래된 임시 저장 5/10(무관) → 예상 5/29
        order(canceled, "2091-05-01", "CONFIRMED", 11000);
        order(canceled, "2091-05-15", "CONFIRMED", 11000);
        order(canceled, "2091-05-25", "CANCELED", 11000);
        order(canceled, "2091-05-10", "DRAFT", 11000);
        long drafted = add(mine, newCustomer("주문중"));   // 마지막 구매 뒤 임시 저장 → 이미 주문이 들어옴 → 제외
        order(drafted, "2091-05-01", "CONFIRMED", 11000);
        order(drafted, "2091-05-15", "CONFIRMED", 11000);
        order(drafted, "2091-06-20", "DRAFT", 11000);
        long future = add(mine, newCustomer("미래"));      // 판매일이 기준일 뒤인 확정 판매 → 제외
        order(future, "2091-05-01", "CONFIRMED", 11000);
        order(future, "2091-05-15", "CONFIRMED", 11000);
        order(future, "2091-07-03", "CONFIRMED", 11000);
        long inactive = add(mine, newCustomer("거래중지"));
        order(inactive, "2091-05-01", "CONFIRMED", 11000);
        order(inactive, "2091-05-15", "CONFIRMED", 11000);
        jdbc.update("UPDATE customer SET status = 'INACTIVE' WHERE customer_id = ?", inactive);
        long deleted = add(mine, newCustomer("삭제"));
        order(deleted, "2091-05-01", "CONFIRMED", 11000);
        order(deleted, "2091-05-15", "CONFIRMED", 11000);
        jdbc.update("UPDATE customer SET is_deleted = TRUE, deleted_at = now() WHERE customer_id = ?", deleted);

        List<RepurchaseReminderRow> rows = mapper.repurchaseCandidates(from, today, until).stream()
                .filter(r -> mine.contains(r.customerId())).toList();

        assertThat(rows).extracting(RepurchaseReminderRow::customerId, RepurchaseReminderRow::purchaseCount,
                        RepurchaseReminderRow::avgIntervalDays, RepurchaseReminderRow::lastOrderDate, RepurchaseReminderRow::expectedDate)
                .containsExactly(
                        tuple(canceled, 2, 14, LocalDate.of(2091, 5, 15), LocalDate.of(2091, 5, 29)),
                        tuple(round, 3, 4, LocalDate.of(2091, 6, 8), LocalDate.of(2091, 6, 12)),
                        tuple(fromEdge, 2, 90, LocalDate.of(2091, 3, 30), LocalDate.of(2091, 6, 28)),
                        tuple(regular, 2, 14, LocalDate.of(2091, 6, 15), LocalDate.of(2091, 6, 29)),
                        tuple(edge, 2, 7, LocalDate.of(2091, 6, 30), LocalDate.of(2091, 7, 7)));
        RepurchaseReminderRow first = rows.get(3);
        assertThat(first.salonName()).startsWith("정기");
        assertThat(first.customerCode()).startsWith("C-");
        assertThat(first.salonTel()).isEqualTo("0311234567");
        assertThat(rows.getFirst().salonTel()).isNull();
    }

    @Test
    @DisplayName("재구매 후보의 주 구매 상품: 기간 안 확정 판매에서 그 상품이 들어간 판매 수가 가장 많은 상품(옵션 합산) → 같으면 금액 큰 상품, "
            + "취소·기간 밖 판매는 세지 않음, 품목이 없으면 null")
    void repurchaseMainProduct() {
        LocalDate today = LocalDate.of(2091, 6, 30);
        long[] perm = newProduct("PM", 2);   // 상품명 "상품PM" — 판매 2건 (옵션 둘을 합산)
        long[] scissors = newProduct("SC", 1);  // 상품명 "상품SC" — 판매 1건이지만 금액 큼
        long[] remover = newProduct("RM", 1);   // 상품명 "상품RM" — 취소·기간 밖에서만 많이 팔림
        long c = newCustomer("주상품");
        long o1 = order(c, "2091-06-01", "CONFIRMED", 11000);
        item(o1, 1, perm[0], 1, 1000);
        item(o1, 2, scissors[0], 1, 90000);
        long o2 = order(c, "2091-06-15", "CONFIRMED", 11000);
        item(o2, 1, perm[1], 1, 1000);
        for (String[] extra : new String[][]{{"2091-06-10", "CANCELED"}, {"2091-06-11", "CANCELED"}, {"2090-11-01", "CONFIRMED"}}) {
            item(order(c, extra[0], extra[1], 11000), 1, remover[0], 1, 500000);
        }
        // 동률: 각 1건씩 → 금액 큰 가위
        long tie = newCustomer("동률");
        item(order(tie, "2091-06-01", "CONFIRMED", 11000), 1, perm[0], 1, 1000);
        item(order(tie, "2091-06-15", "CONFIRMED", 11000), 1, scissors[0], 1, 90000);
        long noItems = newCustomer("품목없음");
        order(noItems, "2091-06-01", "CONFIRMED", 11000);
        order(noItems, "2091-06-15", "CONFIRMED", 11000);

        List<RepurchaseReminderRow> rows = mapper.repurchaseCandidates(today.minusMonths(6), today, today.plusDays(7));

        assertThat(rows).filteredOn(r -> r.customerId() == c).singleElement()
                .extracting(RepurchaseReminderRow::mainProductName).isEqualTo("상품PM");
        assertThat(rows).filteredOn(r -> r.customerId() == tie).singleElement()
                .extracting(RepurchaseReminderRow::mainProductName).isEqualTo("상품SC");
        assertThat(rows).filteredOn(r -> r.customerId() == noItems).singleElement()
                .extracting(RepurchaseReminderRow::mainProductName).isNull();
    }

    // ===== 데이터 도우미 =====

    private static long add(List<Long> ids, long id) {
        ids.add(id);
        return id;
    }

    /** 거래처 — 상호는 "{접두사}통계미용실xxxx" */
    private long newCustomer(String prefix) {
        return jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, ?) RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)),
                prefix + "통계미용실" + UUID.randomUUID().toString().substring(0, 4));
    }

    /** 상품 하나 + 옵션 n 개 → 옵션 ID 들. 상품명은 "상품" + 접두사, 상품코드는 접두사로 시작 */
    private long[] newProduct(String prefix, int skuCount) {
        long categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, randomCategoryCode(), "통계" + UUID.randomUUID());
        String code = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        long productId = jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, ?) RETURNING product_id",
                Long.class, code, categoryId, "상품" + prefix);
        long[] skus = new long[skuCount];
        for (int i = 0; i < skuCount; i++) {
            skus[i] = jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, option_name, sale_price, sort_order) "
                    + "VALUES (?, ?, ?, 5000, ?) RETURNING sku_id", Long.class, productId, code + "-0" + (i + 1), "옵션" + i, i);
        }
        return skus;
    }

    /** 상태별 판매 (합계는 11의 배수 — 공급가액 = 합계 / 11 × 10). 확정·취소 건은 CHECK 에 맞게 일시·사유를 채운다 */
    private long order(long customerId, String orderDate, String status, long total) {
        long supply = total / 11 * 10;
        return jdbc.queryForObject("""
                        INSERT INTO sales_order (order_no, customer_id, order_date, status, total_amount, supply_amount, vat_amount,
                                                 confirmed_at, canceled_at, cancel_reason)
                        VALUES (?, ?, CAST(? AS DATE), ?, ?, ?, ?,
                                CASE WHEN ? <> 'DRAFT' THEN now() END,
                                CASE WHEN ? = 'CANCELED' THEN now() END,
                                CASE WHEN ? = 'CANCELED' THEN '테스트 취소' END)
                        RETURNING order_id""",
                Long.class, "SO-20910101-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)), customerId, orderDate,
                status, total, supply, total - supply, status, status, status);
    }

    /** 품목 한 줄 (금액 = 수량 × 단가 — DB CHECK) */
    private void item(long orderId, int lineNo, long skuId, int quantity, int unitPrice) {
        jdbc.update("""
                INSERT INTO sales_order_item (order_id, line_no, sku_id, sku_code_snapshot, product_name_snapshot, unit_snapshot,
                                              quantity, base_price, unit_price, amount)
                VALUES (?, ?, ?, 'SNAP', '스냅상품', 'EA', ?, ?, ?, ?)""",
                orderId, lineNo, skuId, quantity, unitPrice, unitPrice, quantity * unitPrice);
    }

    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }
}
