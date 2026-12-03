package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.global.config.devdb.MiraeDatabaseBootstrap;
import com.hairlounge.mirae.support.db.EmbeddedPostgresTestDatabase;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.flywaydb.core.Flyway;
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
 * V5 스키마(inventory, inventory_transaction) 제약·기본값·권한·기존 옵션 재고 행 채우기 테스트. (T05-01, 명세: docs/tables/inventory*.md)
 *
 * <p>앱 실행 계정(mirae_app)으로 직접 SQL 을 실행해 운영과 같은 권한에서 검증한다. 각 테스트는 끝나면 롤백된다.
 * 실패를 기대하는 문장은 {@link #failureState} 로 세이브포인트 안에서 실행한다 (S-011). 코드는 무작위 (공유 DB, S-033).</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class InventorySchemaTest {

    /** PostgreSQL 오류 코드 */
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    // ===== 적용 · 기존 데이터 =====

    @Test
    @DisplayName("V5 는 마이그레이션 계정으로 성공 적용되었고, 테이블 2개의 소유자는 mirae_owner 이다")
    void v5AppliedAndOwnedByOwner() {
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());

        assertThat(owner.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '5'", Boolean.class)).isTrue();
        assertThat(owner.queryForList(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'mirae' "
                        + "AND tablename IN ('inventory', 'inventory_transaction')", String.class))
                .hasSize(2)
                .containsOnly("mirae_owner");
    }

    @Test
    @DisplayName("V5 는 그 전에 등록된 옵션(삭제된 옵션 포함)마다 수량 0 재고 행을 만든다 — 임시 스키마를 V4 까지 올리고 옵션을 넣은 뒤 V5 적용")
    void v5BackfillsExistingSkus() {
        // 실제 업무 스키마(mirae)는 이미 V5 라서, 빈 임시 스키마에 같은 마이그레이션을 단계별로 적용해 본다 (끝나면 지운다)
        String schema = "v5probe_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());
        try {
            migrate(schema, "4");
            long productId = owner.queryForObject("INSERT INTO " + schema + ".product (product_code, category_id, product_name) "
                    + "SELECT 'PROBE-1', category_id, '기존 상품' FROM " + schema + ".product_category WHERE category_code = 'ETC' "
                    + "RETURNING product_id", Long.class);
            long liveSku = owner.queryForObject("INSERT INTO " + schema + ".product_sku (product_id, sku_code, option_name, sale_price) "
                    + "VALUES (?, 'PROBE-1-01', '6N', 9000) RETURNING sku_id", Long.class, productId);
            long deletedSku = owner.queryForObject("INSERT INTO " + schema + ".product_sku "
                    + "(product_id, sku_code, option_name, sale_price, is_deleted, deleted_at) "
                    + "VALUES (?, 'PROBE-1-02', '7N', 9000, TRUE, now()) RETURNING sku_id", Long.class, productId);

            migrate(schema, "5");

            assertThat(owner.queryForList("SELECT sku_id, quantity, last_inbound_at FROM " + schema + ".inventory ORDER BY sku_id"))
                    .extracting(r -> r.get("sku_id"), r -> r.get("quantity"), r -> r.get("last_inbound_at"))
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(liveSku, 0, null),
                            org.assertj.core.groups.Tuple.tuple(deletedSku, 0, null));
        } finally {
            owner.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    // ===== inventory =====

    @Test
    @DisplayName("inventory: 옵션만 넣으면 수량 0·최근 입고 없음·변동 일시 기본값, 옵션당 1행(PK), 없는 옵션은 거부(FK)")
    void inventoryDefaultsAndKeys() {
        long skuId = newSku();
        appJdbc.update("INSERT INTO inventory (sku_id) VALUES (?)", skuId);

        Map<String, Object> row = appJdbc.queryForMap("SELECT quantity, last_inbound_at, updated_at FROM inventory WHERE sku_id = ?", skuId);
        assertThat(row.get("quantity")).isEqualTo(0);
        assertThat(row.get("last_inbound_at")).isNull();
        assertThat(row.get("updated_at")).isNotNull();
        assertThat(failureState(() -> appJdbc.update("INSERT INTO inventory (sku_id) VALUES (?)", skuId))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> appJdbc.update("INSERT INTO inventory (sku_id) VALUES (?)", Long.MAX_VALUE)))
                .isEqualTo(FOREIGN_KEY_VIOLATION);
    }

    @Test
    @DisplayName("inventory: 재고는 음수가 될 수 없다 — 앱 검사를 지나친 감소도 DB 가 막는다 (CHECK)")
    void inventoryQuantityNeverNegative() {
        long skuId = newSku();
        appJdbc.update("INSERT INTO inventory (sku_id, quantity) VALUES (?, 3)", skuId);

        assertThat(failureState(() -> appJdbc.update("UPDATE inventory SET quantity = quantity - 4 WHERE sku_id = ?", skuId)))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update("UPDATE inventory SET quantity = quantity - 3 WHERE sku_id = ?", skuId))).isNull();
    }

    // ===== inventory_transaction =====

    @Test
    @DisplayName("inventory_transaction: 모든 유형·출처·사유 enum 값을 DB 가 받는다 (Java enum ↔ CHECK 일치)")
    void allEnumValuesAcceptedByDb() {
        long skuId = newSku();
        for (InventoryTxnType type : InventoryTxnType.values()) {
            boolean sale = type == InventoryTxnType.SALE_OUT || type == InventoryTxnType.SALE_CANCEL_IN;
            boolean adjust = type == InventoryTxnType.ADJUST_IN || type == InventoryTxnType.ADJUST_OUT;
            assertThat(failureState(() -> insertTxn(skuId, type.name(), sale ? InventoryRefType.SALES_ORDER.name() : InventoryRefType.MANUAL.name(),
                    sale ? 1L : null, adjust ? InventoryReasonCode.ETC.name() : null))).as(type.name()).isNull();
        }
        for (InventoryReasonCode reason : InventoryReasonCode.values()) {
            assertThat(failureState(() -> insertTxn(skuId, "ADJUST_OUT", "MANUAL", null, reason.name()))).as(reason.name()).isNull();
        }
        assertThat(failureState(() -> insertTxn(skuId, "TRANSFER", "MANUAL", null, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "INBOUND", "PURCHASE", null, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "ADJUST_OUT", "MANUAL", null, "STOLEN"))).isEqualTo(CHECK_VIOLATION);
    }

    @Test
    @DisplayName("inventory_transaction: 판매 출고·취소 입고는 판매 건(SALES_ORDER + ref_id)에서만, 입고·조정은 직접 입력(MANUAL)에서만")
    void refMustMatchType() {
        long skuId = newSku();

        assertThat(failureState(() -> insertTxn(skuId, "SALE_OUT", "SALES_ORDER", null, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "SALE_OUT", "MANUAL", null, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "SALE_CANCEL_IN", "MANUAL", 1L, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "INBOUND", "SALES_ORDER", 1L, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "ADJUST_IN", "SALES_ORDER", 1L, "ETC"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "SALE_OUT", "SALES_ORDER", 7L, null))).isNull();
        assertThat(failureState(() -> insertTxn(skuId, "INBOUND", "MANUAL", null, null))).isNull();
    }

    @Test
    @DisplayName("inventory_transaction: 조정(증가·감소)은 사유가 필수이고, 입고는 사유 없이 된다")
    void adjustRequiresReason() {
        long skuId = newSku();

        assertThat(failureState(() -> insertTxn(skuId, "ADJUST_IN", "MANUAL", null, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "ADJUST_OUT", "MANUAL", null, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertTxn(skuId, "ADJUST_OUT", "MANUAL", null, "DAMAGED"))).isNull();
        assertThat(failureState(() -> insertTxn(skuId, "INBOUND", "MANUAL", null, null))).isNull();
    }

    @Test
    @DisplayName("inventory_transaction: 수량은 1~99,999, 변동 후 재고는 0 이상, 매입처명은 공백뿐일 수 없고, 없는 옵션은 거부")
    void quantityRangeAndSupplier() {
        long skuId = newSku();
        String sql = "INSERT INTO inventory_transaction (sku_id, txn_type, quantity, quantity_after, ref_type, supplier_name) "
                + "VALUES (?, 'INBOUND', ?, ?, 'MANUAL', ?)";

        assertThat(failureState(() -> appJdbc.update(sql, skuId, 0, 0, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(sql, skuId, 100000, 100000, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(sql, skuId, 1, -1, null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(sql, skuId, 1, 1, "   "))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(sql, Long.MAX_VALUE, 1, 1, null))).isEqualTo(FOREIGN_KEY_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(sql, skuId, 99999, 99999, "OO상사"))).isNull();
    }

    @Test
    @DisplayName("inventory_transaction: 앱 계정은 재고 이력을 등록·조회만 하고 수정·삭제할 수 없다 (원장 위변조 방지, 2026-12-03 승인)")
    void appUserCannotUpdateOrDeleteTransactions() {
        long skuId = newSku();
        long txnId = appJdbc.queryForObject("INSERT INTO inventory_transaction (sku_id, txn_type, quantity, quantity_after, ref_type) "
                + "VALUES (?, 'INBOUND', 5, 5, 'MANUAL') RETURNING txn_id", Long.class, skuId);

        assertThat(appJdbc.queryForObject("SELECT quantity FROM inventory_transaction WHERE txn_id = ?", Integer.class, txnId)).isEqualTo(5);
        assertThat(failureState(() -> appJdbc.update("UPDATE inventory_transaction SET quantity = 50 WHERE txn_id = ?", txnId)))
                .isEqualTo(INSUFFICIENT_PRIVILEGE);
        assertThat(failureState(() -> appJdbc.update("DELETE FROM inventory_transaction WHERE txn_id = ?", txnId)))
                .isEqualTo(INSUFFICIENT_PRIVILEGE);
        // 현재고 테이블은 앱이 바꿀 수 있어야 한다 (입고·출고)
        appJdbc.update("INSERT INTO inventory (sku_id) VALUES (?)", skuId);
        assertThat(failureState(() -> appJdbc.update("UPDATE inventory SET quantity = 5 WHERE sku_id = ?", skuId))).isNull();
    }

    // ===== 도우미 =====

    /** 임시 스키마에 마이그레이션을 target 버전까지 적용한다 (앱 설정과 같은 위치·계정·placeholder) */
    private static void migrate(String schema, String target) {
        Flyway.configure()
                .dataSource(EmbeddedPostgresTestDatabase.get().ownerDataSource())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .placeholders(Map.of("appUser", MiraeDatabaseBootstrap.APP_USER))
                .target(target)
                .load()
                .migrate();
    }

    private int insertTxn(long skuId, String type, String refType, Long refId, String reason) {
        return appJdbc.update("INSERT INTO inventory_transaction (sku_id, txn_type, quantity, quantity_after, ref_type, ref_id, reason_code) "
                + "VALUES (?, ?, 1, 1, ?, ?, ?)", skuId, type, refType, refId, reason);
    }

    /** 새 카테고리·상품 아래 옵션 하나 (재고 행 없이) */
    private long newSku() {
        long categoryId = appJdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, randomCategoryCode(), "재고" + UUID.randomUUID());
        String code = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
        long productId = appJdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '재고상품') "
                + "RETURNING product_id", Long.class, code, categoryId);
        return appJdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, sale_price) VALUES (?, ?, 9000) RETURNING sku_id",
                Long.class, productId, code);
    }

    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }

    /** SQL 을 세이브포인트 안에서 실행하고, 실패하면 PostgreSQL 오류 코드를, 성공하면 null 을 돌려준다 */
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
