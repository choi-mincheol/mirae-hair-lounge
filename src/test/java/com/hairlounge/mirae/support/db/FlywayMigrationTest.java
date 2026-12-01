package com.hairlounge.mirae.support.db;

import com.hairlounge.mirae.global.config.devdb.MiraeDatabaseBootstrap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Flyway V1 마이그레이션과 DB 계정 권한 분리 검증 테스트. (T00-04, ISMS O-3, docs/08-table-spec.md 0.5)
 *
 * <p>두 개의 접속을 비교한다.</p>
 * <ul>
 *   <li>{@code appJdbc}: Spring 이 만든 앱 DataSource = 실행 계정 {@code mirae_app} (실제 앱과 같은 권한)</li>
 *   <li>{@code ownerJdbc}: 마이그레이션 계정 {@code mirae_owner} (스키마 소유자)</li>
 * </ul>
 *
 * <p>권한 검증용 테이블은 "V2 이후 마이그레이션이 테이블을 만드는 상황"을 흉내 내기 위해 소유자 계정으로 직접 만들고,
 * 모든 테스트가 끝난 뒤 삭제한다. 앱 계정의 데이터 변경은 {@code @MybatisTest} 의 자동 롤백으로 되돌려진다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class FlywayMigrationTest {

    /** PostgreSQL 오류 코드 42501 = insufficient_privilege (권한 없음) */
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    /** 권한 검증용 임시 테이블 (V2 이후에 생길 업무 테이블을 흉내 냄) */
    private static final String PROBE_TABLE = "mirae.t00_04_privilege_probe";

    private static JdbcTemplate ownerJdbc;

    @Autowired
    private JdbcTemplate appJdbc;

    /**
     * 소유자 계정으로 검증용 테이블을 만든다.
     * <p>V1 의 ALTER DEFAULT PRIVILEGES 는 "실행 이후 만들어지는 테이블"에 적용되므로, Flyway 가 V1 을 적용한 뒤에 만들어야 한다.
     * {@code @BeforeAll} 시점에는 Spring 컨텍스트(→ Flyway)가 아직 안 떴을 수 있어, 여기서는 접속만 준비하고
     * 테이블은 {@link #createProbeTableIfAbsent()} 로 각 테스트에서 필요할 때 만든다.</p>
     */
    @BeforeAll
    static void setUpOwnerConnection() {
        ownerJdbc = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());
    }

    @AfterAll
    static void dropProbeTable() {
        // 앱 계정의 테스트 트랜잭션이 모두 롤백된 뒤이므로 잠금 대기 없이 삭제된다.
        ownerJdbc.execute("DROP TABLE IF EXISTS " + PROBE_TABLE);
    }

    @Test
    @DisplayName("Flyway V1 이 성공으로 기록되고, mirae 스키마의 소유자는 마이그레이션 계정(mirae_owner)이다")
    void v1IsAppliedAndSchemaIsOwnedByOwner() {
        Boolean v1Success = ownerJdbc.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '1'", Boolean.class);
        String schemaOwner = ownerJdbc.queryForObject(
                "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'mirae'", String.class);

        assertThat(v1Success).isTrue();
        assertThat(schemaOwner).isEqualTo(MiraeDatabaseBootstrap.OWNER_USER);
    }

    @Test
    @DisplayName("앱 계정(mirae_app)은 mirae 스키마에 테이블을 만들 수 없다 (DDL 권한 없음)")
    void appUserCannotCreateTableInMiraeSchema() {
        assertThatThrownBy(() -> appJdbc.execute("CREATE TABLE mirae.t00_04_should_fail (id INT)"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    @Test
    @DisplayName("앱 계정(mirae_app)은 public 스키마에도 테이블을 만들 수 없다 (우회 경로 차단)")
    void appUserCannotCreateTableInPublicSchema() {
        assertThatThrownBy(() -> appJdbc.execute("CREATE TABLE public.t00_04_should_fail (id INT)"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    @Test
    @DisplayName("소유자가 나중에 만든 테이블에 앱 계정은 자동으로 조회·등록·수정·삭제 권한을 가진다 (기본 권한 부여)")
    void appUserGetsDmlOnTablesCreatedLaterByOwner() {
        createProbeTableIfAbsent();

        appJdbc.update("INSERT INTO " + PROBE_TABLE + " (code) VALUES (?)", "A-001");
        int updated = appJdbc.update("UPDATE " + PROBE_TABLE + " SET code = ? WHERE code = ?", "A-002", "A-001");
        Integer count = appJdbc.queryForObject(
                "SELECT count(*) FROM " + PROBE_TABLE + " WHERE code = ?", Integer.class, "A-002");
        int deleted = appJdbc.update("DELETE FROM " + PROBE_TABLE + " WHERE code = ?", "A-002");

        assertThat(updated).isEqualTo(1);
        assertThat(count).isEqualTo(1);
        assertThat(deleted).isEqualTo(1);
    }

    @Test
    @DisplayName("앱 계정은 소유자가 만든 테이블을 삭제(DROP)할 수 없다")
    void appUserCannotDropTable() {
        createProbeTableIfAbsent();

        assertThatThrownBy(() -> appJdbc.execute("DROP TABLE " + PROBE_TABLE))
                .isInstanceOf(DataAccessException.class)
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    @Test
    @DisplayName("유일 제약 위반은 Spring 의 DuplicateKeyException 으로 변환된다 (→ 409 DUPLICATE_RESOURCE 응답의 전제)")
    void uniqueViolationIsTranslatedToDuplicateKeyException() {
        createProbeTableIfAbsent();
        appJdbc.update("INSERT INTO " + PROBE_TABLE + " (code) VALUES (?)", "DUP-001");

        assertThatThrownBy(() -> appJdbc.update("INSERT INTO " + PROBE_TABLE + " (code) VALUES (?)", "DUP-001"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    /**
     * 소유자 계정으로 검증용 테이블을 만든다. (V2 이후 업무 테이블과 같은 규칙: IDENTITY 식별자 + 유일 제약)
     * <p>테스트 실행 시점에는 Spring 컨텍스트가 떠서 Flyway V1 이 이미 적용된 상태다.</p>
     */
    private static void createProbeTableIfAbsent() {
        ownerJdbc.execute("CREATE TABLE IF NOT EXISTS " + PROBE_TABLE + " ("
                + "id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, "
                + "code VARCHAR(20) NOT NULL UNIQUE)");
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
