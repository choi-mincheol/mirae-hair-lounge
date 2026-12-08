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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 매출 집계 SQL 테스트 — T07-01 대시보드 요약·일별·상품별·거래처별 ({@link SalesStatisticsMapper}).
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

    // ===== 데이터 도우미 =====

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
