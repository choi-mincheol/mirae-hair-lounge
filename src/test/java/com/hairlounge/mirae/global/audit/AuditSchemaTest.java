package com.hairlounge.mirae.global.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;

import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V7 스키마(audit_log) 제약·권한 테스트 — 앱 실행 계정(mirae_app)으로 직접 SQL 을 실행한다. 각 테스트는 끝나면 롤백된다. (T08-01)
 *
 * <p>핵심: 앱 계정은 감사 로그를 <b>수정·삭제할 수 없다</b> (위변조 방지, ISMS L-3). 행위·대상 종류는 Java enum 과 DB CHECK 가 같아야 한다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class AuditSchemaTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private AuditLogMapper mapper;

    @ParameterizedTest
    @EnumSource(AuditAction.class)
    @DisplayName("행위 enum 의 값은 모두 DB CHECK 가 허용한다 (Mapper 로 저장)")
    void everyActionAllowed(AuditAction action) {
        assertThat(mapper.insert(new AuditLogInsertParam(1L, action, AuditTargetType.USER, 1L, null, null))).isOne();
    }

    @ParameterizedTest
    @EnumSource(AuditTargetType.class)
    @DisplayName("대상 종류 enum 의 값은 모두 DB CHECK 가 허용한다 (Mapper 로 저장)")
    void everyTargetTypeAllowed(AuditTargetType type) {
        assertThat(mapper.insert(new AuditLogInsertParam(1L, AuditAction.CREATE, type, 1L, "{\"a\":1}", "127.0.0.1"))).isOne();
    }

    /** 한 문장이 실패하면 PostgreSQL 트랜잭션이 중단(25P02)되므로 경우마다 따로 실행한다 */
    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO audit_log (action, target_type) VALUES ('HACK', 'USER')",
            "INSERT INTO audit_log (action, target_type) VALUES ('CREATE', 'ORDER')",
            "INSERT INTO audit_log (action, target_type, detail) VALUES ('CREATE', 'USER', '[1]')",
            "INSERT INTO audit_log (action, target_type, detail) VALUES ('CREATE', 'USER', '\"x\"')"})
    @DisplayName("정해지지 않은 행위·대상 종류, JSON 객체가 아닌 상세(배열·문자열)는 거절한다")
    void restrictedValues(String sql) {
        assertSqlState(() -> appJdbc.update(sql), CHECK_VIOLATION);
    }

    @Test
    @DisplayName("앱 계정은 감사 로그를 등록·조회할 수 있지만 수정할 수 없다 (ISMS L-3)")
    void appUserCannotUpdate() {
        appJdbc.update("INSERT INTO audit_log (action, target_type) VALUES ('CREATE', 'USER')");
        assertThat(appJdbc.queryForObject("SELECT count(*) FROM audit_log", Integer.class)).isPositive();
        assertSqlState(() -> appJdbc.update("UPDATE audit_log SET client_ip = '10.0.0.1'"), INSUFFICIENT_PRIVILEGE);
    }

    @Test
    @DisplayName("앱 계정은 감사 로그를 삭제할 수 없다 (ISMS L-3 — 3년 보관 후 정리는 별도 계정 작업, T08-03 이후)")
    void appUserCannotDelete() {
        assertSqlState(() -> appJdbc.update("DELETE FROM audit_log"), INSUFFICIENT_PRIVILEGE);
    }

    private static void assertSqlState(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String state) {
        assertThatThrownBy(call).satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(state));
    }

    private static String sqlState(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
