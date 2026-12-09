package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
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
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V8 스키마(receipt + 감사 로그 대상 종류 RECEIPT) 제약·기본값·권한 테스트. (T09-01, 명세: docs/tables/receipt.md)
 *
 * <p>앱 실행 계정(mirae_app)으로 직접 SQL 을 실행해 운영과 같은 권한에서 검증한다. 각 테스트는 끝나면 롤백된다.
 * 실패를 기대하는 문장은 {@link #failureState} 로 세이브포인트 안에서 실행한다 (S-011). 거래처 코드는 무작위 (공유 DB, S-033).
 * 감사 로그 대상 enum ↔ CHECK 일치는 {@code AuditSchemaTest} 가 확인한다 (RECEIPT 포함).</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class ReceiptSchemaTest {

    /** PostgreSQL 오류 코드 */
    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String NOT_NULL_VIOLATION = "23502";

    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("V8 는 마이그레이션 계정으로 성공 적용되었고, receipt 소유자는 mirae_owner, 앱 계정은 조회·등록·수정(논리 삭제) 권한이 있다")
    void v8AppliedAndOwnedByOwner() {
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());

        assertThat(owner.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '8'", Boolean.class)).isTrue();
        assertThat(owner.queryForObject(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'mirae' AND tablename = 'receipt'", String.class))
                .isEqualTo("mirae_owner");
        for (String privilege : new String[]{"SELECT", "INSERT", "UPDATE"}) {
            assertThat(appJdbc.queryForObject("SELECT has_table_privilege(current_user, 'mirae.receipt', ?)", Boolean.class,
                    privilege)).as(privilege).isTrue();
        }
    }

    @Test
    @DisplayName("기본값: 삭제 안 됨(FALSE)·등록/수정 일시 자동, 메모는 비워도 된다")
    void defaults() {
        long customerId = newCustomer();
        long receiptId = appJdbc.queryForObject("INSERT INTO receipt (customer_id, receipt_date, amount, method) "
                + "VALUES (?, '2026-12-09', 50000, 'CASH') RETURNING receipt_id", Long.class, customerId);

        Map<String, Object> row = appJdbc.queryForMap("SELECT is_deleted, memo, created_at, updated_at FROM receipt WHERE receipt_id = ?",
                receiptId);
        assertThat(row.get("is_deleted")).isEqualTo(false);
        assertThat(row.get("memo")).isNull();
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();
    }

    @Test
    @DisplayName("수금 방법: 모든 enum 값을 DB 가 받고, 정의되지 않은 값·빈 값은 거부한다")
    void allMethodsAcceptedByDb() {
        long customerId = newCustomer();
        for (ReceiptMethod method : ReceiptMethod.values()) {
            assertThat(failureState(() -> insert(customerId, "1000", method.name()))).as(method.name()).isNull();
        }
        assertThat(failureState(() -> insert(customerId, "1000", "BANK"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insert(customerId, "1000", null))).isEqualTo(NOT_NULL_VIOLATION);
    }

    @Test
    @DisplayName("금액은 0 보다 커야 한다 (0·음수 거부), 원 단위 12자리까지")
    void amountMustBePositive() {
        long customerId = newCustomer();
        assertThat(failureState(() -> insert(customerId, "1", "CASH"))).isNull();
        assertThat(failureState(() -> insert(customerId, "999999999999", "CASH"))).isNull();
        assertThat(failureState(() -> insert(customerId, "0", "CASH"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insert(customerId, "-1000", "CASH"))).isEqualTo(CHECK_VIOLATION);
    }

    @Test
    @DisplayName("없는 거래처는 거부(FK), 삭제된 수금은 삭제 일시가 있어야 한다")
    void foreignKeyAndDeletedAt() {
        assertThat(failureState(() -> insert(-1L, "1000", "CASH"))).isEqualTo(FOREIGN_KEY_VIOLATION);

        long customerId = newCustomer();
        assertThat(failureState(() -> appJdbc.update("INSERT INTO receipt (customer_id, receipt_date, amount, method, is_deleted) "
                + "VALUES (?, '2026-12-09', 1000, 'CASH', TRUE)", customerId))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update("INSERT INTO receipt (customer_id, receipt_date, amount, method, is_deleted, deleted_at) "
                + "VALUES (?, '2026-12-09', 1000, 'CASH', TRUE, now())", customerId))).isNull();
    }

    @Test
    @DisplayName("감사 로그(V8 변경): RECEIPT 대상 기록을 받고, 정의되지 않은 대상은 여전히 거부 — 감사 로그 수정·삭제 불가 권한은 그대로")
    void auditLogAcceptsReceiptTarget() {
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO audit_log (action, target_type, target_id) VALUES ('CREATE', 'RECEIPT', 1)"))).isNull();
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO audit_log (action, target_type, target_id) VALUES ('CREATE', 'PAYMENT', 1)"))).isEqualTo(CHECK_VIOLATION);
        assertThat(appJdbc.queryForObject("SELECT has_table_privilege(current_user, 'mirae.audit_log', 'UPDATE')", Boolean.class)).isFalse();
        assertThat(appJdbc.queryForObject("SELECT has_table_privilege(current_user, 'mirae.audit_log', 'DELETE')", Boolean.class)).isFalse();
    }

    // ===== 도우미 =====

    private void insert(long customerId, String amount, String method) {
        appJdbc.update("INSERT INTO receipt (customer_id, receipt_date, amount, method) VALUES (?, '2026-12-09', ?::numeric, ?)",
                customerId, amount, method);
    }

    private long newCustomer() {
        return appJdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, '수금스키마 미용실') RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)));
    }

    /** 문장을 세이브포인트 안에서 실행하고 실패하면 SQLSTATE, 성공하면 null (S-011 — 바깥 트랜잭션을 깨지 않음) */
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
