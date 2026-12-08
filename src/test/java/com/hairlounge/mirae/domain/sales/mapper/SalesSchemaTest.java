package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.support.db.EmbeddedPostgresTestDatabase;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V6 스키마(doc_sequence, sales_order, sales_order_item) 제약·기본값·연쇄 삭제·권한 테스트. (T06-01, 명세: docs/tables/{doc_sequence,sales_order,sales_order_item}.md)
 *
 * <p>앱 실행 계정(mirae_app)으로 직접 SQL 을 실행해 운영과 같은 권한에서 검증한다. 각 테스트는 끝나면 롤백된다.
 * 실패를 기대하는 문장은 {@link #failureState} 로 세이브포인트 안에서 실행한다 (S-011). 코드·번호는 무작위 (공유 DB, S-033).</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class SalesSchemaTest {

    /** PostgreSQL 오류 코드 */
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    // ===== 적용 =====

    @Test
    @DisplayName("V6 는 마이그레이션 계정으로 성공 적용되었고, 테이블 3개의 소유자는 mirae_owner, 앱 계정은 수정·삭제 권한이 있다 (DRAFT 삭제)")
    void v6AppliedAndOwnedByOwner() {
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());

        assertThat(owner.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '6'", Boolean.class)).isTrue();
        assertThat(owner.queryForList(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'mirae' "
                        + "AND tablename IN ('doc_sequence', 'sales_order', 'sales_order_item')", String.class))
                .hasSize(3)
                .containsOnly("mirae_owner");
        for (String table : new String[]{"doc_sequence", "sales_order", "sales_order_item"}) {
            for (String privilege : new String[]{"SELECT", "INSERT", "UPDATE", "DELETE"}) {
                assertThat(appJdbc.queryForObject("SELECT has_table_privilege(current_user, ?, ?)", Boolean.class,
                        "mirae." + table, privilege)).as(table + " " + privilege).isTrue();
            }
        }
    }

    // ===== doc_sequence =====

    @Test
    @DisplayName("doc_sequence: 모든 문서 종류(enum)를 DB 가 받고, 정의되지 않은 종류·0 이하 번호·같은 종류+일자 중복은 거부한다")
    void docSequenceConstraints() {
        String date = "2199-01-" + String.format("%02d", 1 + ThreadLocalRandom.current().nextInt(28));
        for (DocSequenceType type : DocSequenceType.values()) {
            // 이미 같은 날짜 행이 있을 수 있어(공유 DB) 먼 미래 날짜 + 지운 뒤 확인
            appJdbc.update("DELETE FROM doc_sequence WHERE seq_type = ? AND seq_date = ?::date", type.name(), date);
            assertThat(failureState(() -> appJdbc.update(
                    "INSERT INTO doc_sequence (seq_type, seq_date, last_value) VALUES (?, ?::date, 1)", type.name(), date)))
                    .as(type.name()).isNull();
            assertThat(failureState(() -> appJdbc.update(
                    "INSERT INTO doc_sequence (seq_type, seq_date, last_value) VALUES (?, ?::date, 1)", type.name(), date)))
                    .isEqualTo(UNIQUE_VIOLATION);
        }
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO doc_sequence (seq_type, seq_date, last_value) VALUES ('RECEIPT', ?::date, 1)", date)))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO doc_sequence (seq_type, seq_date, last_value) VALUES ('SALES_ORDER', '2199-02-01', 0)")))
                .isEqualTo(CHECK_VIOLATION);
    }

    // ===== sales_order =====

    @Test
    @DisplayName("sales_order: 기본값(DRAFT·금액 0·등록/수정 일시), 판매번호 유일, 없는 거래처 거부(FK)")
    void salesOrderDefaultsAndKeys() {
        long customerId = newCustomer();
        String orderNo = randomOrderNo();
        long orderId = appJdbc.queryForObject("INSERT INTO sales_order (order_no, customer_id, order_date) VALUES (?, ?, '2026-12-08') "
                + "RETURNING order_id", Long.class, orderNo, customerId);

        Map<String, Object> row = appJdbc.queryForMap("SELECT status, total_amount, supply_amount, vat_amount, created_at, updated_at "
                + "FROM sales_order WHERE order_id = ?", orderId);
        assertThat(row.get("status")).isEqualTo("DRAFT");
        assertThat(row.get("total_amount").toString()).isEqualTo("0");
        assertThat(row.get("supply_amount").toString()).isEqualTo("0");
        assertThat(row.get("vat_amount").toString()).isEqualTo("0");
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();
        assertThat(failureState(() -> insertOrder(orderNo, customerId, "DRAFT", "0", "0", "0"))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> insertOrder(randomOrderNo(), Long.MAX_VALUE, "DRAFT", "0", "0", "0")))
                .isEqualTo(FOREIGN_KEY_VIOLATION);
    }

    @Test
    @DisplayName("sales_order: 모든 상태(enum)를 DB 가 받는다 — 확정·취소는 일시·사유가 있어야 한다, 정의되지 않은 상태는 거부")
    void allStatusesAcceptedByDb() {
        long customerId = newCustomer();
        for (SalesOrderStatus status : SalesOrderStatus.values()) {
            assertThat(failureState(() -> appJdbc.update(
                    "INSERT INTO sales_order (order_no, customer_id, order_date, status, confirmed_at, canceled_at, cancel_reason) "
                            + "VALUES (?, ?, '2026-12-08', ?, "
                            + "CASE WHEN ? <> 'DRAFT' THEN now() END, CASE WHEN ? = 'CANCELED' THEN now() END, "
                            + "CASE WHEN ? = 'CANCELED' THEN '거래처 요청' END)",
                    randomOrderNo(), customerId, status.name(), status.name(), status.name(), status.name())))
                    .as(status.name()).isNull();
        }
        assertThat(failureState(() -> insertOrder(randomOrderNo(), customerId, "SHIPPED", "0", "0", "0"))).isEqualTo(CHECK_VIOLATION);
    }

    @Test
    @DisplayName("sales_order: 판매번호 형식 SO-yyyyMMdd-0001 (4~8자리 순번)만, 공급가액+세액=합계, 금액 음수 불가")
    void salesOrderNumberAndAmountRules() {
        long customerId = newCustomer();
        for (String bad : new String[]{"SO-20261208-001", "SO-2026128-0001", "so-20261208-0001", "SO-20261208-ABCD", "PO-20261208-0001"}) {
            assertThat(failureState(() -> insertOrder(bad, customerId, "DRAFT", "0", "0", "0"))).as(bad).isEqualTo(CHECK_VIOLATION);
        }
        // 하루 9,999건을 넘으면 자릿수가 늘어난다
        assertThat(failureState(() -> insertOrder("SO-21990101-" + (10000 + ThreadLocalRandom.current().nextInt(89999999)),
                customerId, "DRAFT", "0", "0", "0"))).isNull();

        assertThat(failureState(() -> insertOrder(randomOrderNo(), customerId, "DRAFT", "11000", "10000", "1000"))).isNull();
        assertThat(failureState(() -> insertOrder(randomOrderNo(), customerId, "DRAFT", "11000", "10000", "999")))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertOrder(randomOrderNo(), customerId, "DRAFT", "-1", "0", "-1")))
                .isEqualTo(CHECK_VIOLATION);
    }

    @Test
    @DisplayName("sales_order: 확정 건은 확정 일시 필수, 취소 건은 취소 일시·사유 필수(공백만 불가)")
    void confirmAndCancelRequireTimestamps() {
        long customerId = newCustomer();
        String base = "INSERT INTO sales_order (order_no, customer_id, order_date, status, confirmed_at, canceled_at, cancel_reason) "
                + "VALUES (?, ?, '2026-12-08', ?, ?::timestamptz, ?::timestamptz, ?)";
        assertThat(failureState(() -> appJdbc.update(base, randomOrderNo(), customerId, "CONFIRMED", null, null, null)))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(base, randomOrderNo(), customerId, "CANCELED", "2026-12-08T10:00:00Z", null, "사유")))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(base, randomOrderNo(), customerId, "CANCELED",
                "2026-12-08T10:00:00Z", "2026-12-08T11:00:00Z", null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(base, randomOrderNo(), customerId, "CANCELED",
                "2026-12-08T10:00:00Z", "2026-12-08T11:00:00Z", "  "))).isEqualTo(CHECK_VIOLATION);
        // 확정 없이 바로 취소할 수 없다 (취소는 확정 건만)
        assertThat(failureState(() -> appJdbc.update(base, randomOrderNo(), customerId, "CANCELED",
                null, "2026-12-08T11:00:00Z", "사유"))).isEqualTo(CHECK_VIOLATION);
    }

    // ===== sales_order_item =====

    @Test
    @DisplayName("sales_order_item: 금액=수량×단가, 수량 1~99,999, 행 번호 1~100, 같은 판매에 같은 옵션·같은 행 번호 중복 불가, 없는 옵션 거부")
    void itemConstraints() {
        long orderId = newOrder();
        long skuId = newSku();
        long otherSku = newSku();
        assertThat(failureState(() -> insertItem(orderId, 1, skuId, 3, "9000", "27000"))).isNull();

        assertThat(failureState(() -> insertItem(orderId, 2, otherSku, 3, "9000", "27001"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 2, otherSku, 0, "9000", "0"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 2, otherSku, 100000, "1", "100000"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 0, otherSku, 1, "1", "1"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 101, otherSku, 1, "1", "1"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 2, otherSku, 1, "-1", "-1"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 2, skuId, 1, "1", "1"))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 1, otherSku, 1, "1", "1"))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 2, Long.MAX_VALUE, 1, "1", "1"))).isEqualTo(FOREIGN_KEY_VIOLATION);
        assertThat(failureState(() -> insertItem(orderId, 2, otherSku, 1, "0", "0"))).isNull();
    }

    @Test
    @DisplayName("sales_order_item: 판매(DRAFT)를 지우면 품목도 함께 지워진다 (ON DELETE CASCADE)")
    void deletingOrderCascadesItems() {
        long orderId = newOrder();
        insertItem(orderId, 1, newSku(), 2, "5000", "10000");
        insertItem(orderId, 2, newSku(), 1, "7000", "7000");

        appJdbc.update("DELETE FROM sales_order WHERE order_id = ?", orderId);

        assertThat(appJdbc.queryForObject("SELECT count(*) FROM sales_order_item WHERE order_id = ?", Integer.class, orderId)).isZero();
    }

    // ===== 도우미 =====

    private void insertOrder(String orderNo, long customerId, String status, String total, String supply, String vat) {
        appJdbc.update("INSERT INTO sales_order (order_no, customer_id, order_date, status, total_amount, supply_amount, vat_amount) "
                + "VALUES (?, ?, '2026-12-08', ?, ?::numeric, ?::numeric, ?::numeric)", orderNo, customerId, status, total, supply, vat);
    }

    private void insertItem(long orderId, int lineNo, long skuId, int quantity, String unitPrice, String amount) {
        appJdbc.update("INSERT INTO sales_order_item (order_id, line_no, sku_id, sku_code_snapshot, product_name_snapshot, unit_snapshot, "
                        + "quantity, base_price, unit_price, amount) VALUES (?, ?, ?, 'SNAP-01', '스냅샷 상품', 'EA', ?, ?::numeric, ?::numeric, ?::numeric)",
                orderId, lineNo, skuId, quantity, unitPrice, unitPrice, amount);
    }

    private long newOrder() {
        return appJdbc.queryForObject("INSERT INTO sales_order (order_no, customer_id, order_date) VALUES (?, ?, '2026-12-08') "
                + "RETURNING order_id", Long.class, randomOrderNo(), newCustomer());
    }

    private long newCustomer() {
        String code = "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999));
        return appJdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, '판매스키마 미용실') RETURNING customer_id",
                Long.class, code);
    }

    private long newSku() {
        long categoryId = appJdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, randomCategoryCode(), "판매" + UUID.randomUUID());
        String code = "S" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
        long productId = appJdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '판매상품') "
                + "RETURNING product_id", Long.class, code, categoryId);
        return appJdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, sale_price) VALUES (?, ?, 9000) RETURNING sku_id",
                Long.class, productId, code);
    }

    /** 다른 테스트와 겹치지 않는 먼 미래 날짜 + 8자리 순번 */
    private static String randomOrderNo() {
        return "SO-21991231-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999));
    }

    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }

    /** 문장을 세이브포인트 안에서 실행하고, 실패하면 SQL 상태 코드를 돌려준다 (성공하면 null) — S-011 */
    private String failureState(Runnable sql) {
        TransactionTemplate nested = new TransactionTemplate(transactionManager);
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        try {
            nested.executeWithoutResult(status -> sql.run());
            return null;
        } catch (DataAccessException e) {
            return sqlState(e);
        }
    }

    private static String sqlState(Throwable ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
            cause = cause.getCause();
        }
        return null;
    }
}
