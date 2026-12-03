package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.support.db.EmbeddedPostgresTestDatabase;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
 * V4 스키마(customer, customer_code_seq) 제약·기본값·권한 테스트. (T04-01, 명세: docs/tables/customer.md)
 *
 * <p>앱 실행 계정(mirae_app)으로 직접 SQL 을 실행해 운영과 같은 권한에서 검증한다. 각 테스트는 끝나면 롤백된다.
 * DB 는 테스트 클래스 간 공유되므로 코드·사업자번호는 매번 무작위로 만든다 (S-033).
 * 실패를 기대하는 문장은 {@link #failureState} 로 세이브포인트 안에서 실행한다 (S-011).</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class CustomerSchemaTest {

    /** PostgreSQL 오류 코드 */
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String STRING_TOO_LONG = "22001";

    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("10자리 옛 휴대폰 번호(011-123-4567)는 받아들인다")
    void tenDigitMobileAccepted() {
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO customer (customer_code, salon_name, owner_phone) VALUES (?, '옛번호', '0111234567')", randomCode())))
                .isNull();
    }

    @Test
    @DisplayName("V4 는 마이그레이션 계정으로 성공 적용되었고, 테이블·시퀀스의 소유자는 mirae_owner 이다")
    void v4AppliedAndOwnedByOwner() {
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());

        assertThat(owner.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '4'", Boolean.class)).isTrue();
        assertThat(owner.queryForObject(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'mirae' AND tablename = 'customer'", String.class))
                .isEqualTo("mirae_owner");
        assertThat(owner.queryForObject(
                "SELECT sequenceowner FROM pg_sequences WHERE schemaname = 'mirae' AND sequencename = 'customer_code_seq'",
                String.class)).isEqualTo("mirae_owner");
    }

    @Test
    @DisplayName("앱 계정은 코드 시퀀스를 쓸 수 있고(nextval), 번호는 계속 올라간다")
    void appCanUseCodeSequence() {
        long first = appJdbc.queryForObject("SELECT nextval('customer_code_seq')", Long.class);
        long second = appJdbc.queryForObject("SELECT nextval('customer_code_seq')", Long.class);

        assertThat(second).isGreaterThan(first);
    }

    @Test
    @DisplayName("필수 값(코드·상호)만 넣으면 상태 ACTIVE, 삭제 안 됨, 등록·수정 일시가 기본값으로 채워진다")
    void defaults() {
        long id = insert(randomCode(), "기본값 미용실", null, null);

        Map<String, Object> row = appJdbc.queryForMap(
                "SELECT status, is_deleted, deleted_at, created_at, updated_at FROM customer WHERE customer_id = ?", id);

        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("is_deleted")).isEqualTo(false);
        assertThat(row.get("deleted_at")).isNull();
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();
    }

    @ParameterizedTest(name = "\"{0}\" → 거부")
    @ValueSource(strings = {"C-1", "C-123", "D-0001", "C0001", "c-0001", "C-123456789"})
    @DisplayName("거래처 코드는 C- + 숫자 4~8자리만 허용한다")
    void codeFormat(String code) {
        assertThat(failureState(() -> insert(code, "코드 미용실", null, null))).isIn(CHECK_VIOLATION, STRING_TOO_LONG);
    }

    @Test
    @DisplayName("거래처 코드는 유일하다 — 삭제된 거래처의 코드도 다시 쓸 수 없다, 상호는 공백만으로 둘 수 없다")
    void codeUniqueAndNameNotBlank() {
        String code = randomCode();
        long id = insert(code, "원래 미용실", null, null);
        appJdbc.update("UPDATE customer SET is_deleted = TRUE, deleted_at = now() WHERE customer_id = ?", id);

        assertThat(failureState(() -> insert(code, "새 미용실", null, null))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> insert(randomCode(), "   ", null, null))).isEqualTo(CHECK_VIOLATION);
    }

    @ParameterizedTest(name = "휴대폰 \"{0}\" → 거부")
    @ValueSource(strings = {"010-1234-5678", "0212345678", "0101234567X", "010123456", "010123456789"})
    @DisplayName("대표자 휴대폰은 숫자만, 01X + 8~9자리만 저장된다 (하이픈·지역번호·자릿수 이상 거부)")
    void ownerPhoneFormat(String phone) {
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO customer (customer_code, salon_name, owner_phone) VALUES (?, '휴대폰', ?)", randomCode(), phone)))
                .isIn(CHECK_VIOLATION, STRING_TOO_LONG);
    }

    @Test
    @DisplayName("매장 전화·사업자번호·우편번호는 숫자만 정해진 자릿수로, 상태는 ACTIVE·INACTIVE 만, 삭제 시 삭제 일시 필수")
    void otherChecks() {
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO customer (customer_code, salon_name, salon_tel) VALUES (?, '전화', '12345678')", randomCode())))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO customer (customer_code, salon_name, salon_tel) VALUES (?, '전화', '02-123-456')", randomCode())))
                .isEqualTo(CHECK_VIOLATION);
        // 하이픈 넣은 11자는 CHECK 보다 먼저 칼럼 길이(VARCHAR(10))에 걸린다 — 어느 쪽이든 DB 가 거부하면 된다
        assertThat(failureState(() -> insert(randomCode(), "사업자", "123-45-6789", null))).isIn(CHECK_VIOLATION, STRING_TOO_LONG);
        assertThat(failureState(() -> insert(randomCode(), "사업자", "123456789", null))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO customer (customer_code, salon_name, zip_code) VALUES (?, '우편', '1234')", randomCode())))
                .isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insert(randomCode(), "상태", null, "DELETED"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO customer (customer_code, salon_name, is_deleted) VALUES (?, '삭제', TRUE)", randomCode())))
                .isEqualTo(CHECK_VIOLATION);
        // 올바른 값은 들어간다
        assertThat(appJdbc.update("INSERT INTO customer (customer_code, salon_name, owner_phone, salon_tel, business_no, zip_code) "
                + "VALUES (?, '정상', '01012345678', '021234567', ?, '06236')", randomCode(), randomBusinessNo())).isEqualTo(1);
    }

    @Test
    @DisplayName("Java CustomerStatus 의 모든 값은 DB CHECK 제약이 받아들인다 (enum ↔ CHECK 일치)")
    void allEnumValuesAcceptedByDb() {
        for (CustomerStatus status : CustomerStatus.values()) {
            assertThat(failureState(() -> insert(randomCode(), "상태 " + status, null, status.name()))).isNull();
        }
    }

    @Test
    @DisplayName("사업자번호는 삭제되지 않은 거래처끼리만 유일하다 — 삭제된 거래처의 번호는 다시 쓸 수 있고, 번호 없는 거래처는 여럿 가능")
    void businessNoPartialUnique() {
        String businessNo = randomBusinessNo();
        long first = insert(randomCode(), "첫 미용실", businessNo, null);

        assertThat(failureState(() -> insert(randomCode(), "같은 번호", businessNo, null))).isEqualTo(UNIQUE_VIOLATION);

        appJdbc.update("UPDATE customer SET is_deleted = TRUE, deleted_at = now() WHERE customer_id = ?", first);
        assertThat(failureState(() -> insert(randomCode(), "폐업 후 재등록", businessNo, null))).isNull();
        assertThat(failureState(() -> insert(randomCode(), "번호 없음1", null, null))).isNull();
        assertThat(failureState(() -> insert(randomCode(), "번호 없음2", null, null))).isNull();
    }

    // ===== 도우미 =====

    /** 무작위 거래처 코드 — 시퀀스 번호(작은 수)와 겹치지 않게 8자리 */
    static String randomCode() {
        return "C-" + ThreadLocalRandom.current().nextInt(10_000_000, 100_000_000);
    }

    /** 무작위 사업자번호 (숫자 10자리) */
    static String randomBusinessNo() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
    }

    private long insert(String code, String salonName, String businessNo, String status) {
        return appJdbc.queryForObject("INSERT INTO customer (customer_code, salon_name, business_no, status) "
                        + "VALUES (?, ?, ?, COALESCE(?, 'ACTIVE')) RETURNING customer_id",
                Long.class, code, salonName, businessNo, status);
    }

    /** 세이브포인트(중첩 트랜잭션) 안에서 실행하고, 실패하면 PostgreSQL 오류 코드를 돌려준다 (성공하면 null) */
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

    /** 예외 원인에서 PostgreSQL 오류 코드(SQLState)를 꺼낸다. */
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
