package com.hairlounge.mirae.domain.user.mapper;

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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V2 스키마(app_user, password_history, login_history) 제약·기본값·권한 테스트. (T01-01, 명세: docs/tables/*.md)
 *
 * <p>DB 제약은 앱 코드가 실수해도 잘못된 데이터가 들어가지 않게 하는 마지막 방어선이다.
 * 앱 실행 계정(mirae_app)으로 직접 SQL 을 실행해 운영과 같은 권한에서 검증한다. 각 테스트는 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class UserSchemaTest {

    /** PostgreSQL 오류 코드 */
    private static final String CHECK_VIOLATION = "23514";
    private static final String STRING_TOO_LONG = "22001";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Autowired
    private JdbcTemplate appJdbc;

    // ===== app_user =====

    @Test
    @DisplayName("app_user: 필수 값만 넣으면 상태 ACTIVE, 실패 0회, 비밀번호 변경 강제, 등록·수정 일시가 기본값으로 채워진다")
    void appUserDefaults() {
        long userId = insertUser("defaults01", "ADMIN");

        Map<String, Object> row = appJdbc.queryForMap(
                "SELECT status, failed_login_count, must_change_password, created_at, updated_at, locked_until "
                        + "FROM app_user WHERE user_id = ?", userId);

        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("failed_login_count")).isEqualTo(0);
        assertThat(row.get("must_change_password")).isEqualTo(true);
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();
        assertThat(row.get("locked_until")).isNull();
    }

    @ParameterizedTest(name = "\"{0}\" → 거부")
    @ValueSource(strings = {"abc", "Admin", "admin!", "한글아이디", "a_bcd", "abcdefghijklmnopqrstu"})
    @DisplayName("app_user: 아이디는 영문 소문자·숫자 4~20자만 허용한다 (3자, 대문자, 특수문자, 한글, 21자 거부)")
    void loginIdFormatIsEnforced(String loginId) {
        // 21자는 CHECK 보다 먼저 컬럼 길이(VARCHAR(20)) 제한에 걸린다 — 어느 쪽이든 DB 가 거부하면 된다
        assertThatThrownBy(() -> insertUser(loginId, "USER"))
                .satisfies(ex -> assertThat(sqlState(ex)).isIn(CHECK_VIOLATION, STRING_TOO_LONG));
    }

    @ParameterizedTest(name = "\"{0}\" → 허용")
    @ValueSource(strings = {"abcd", "staff01", "a1b2c3d4e5f6g7h8i9j0"})
    @DisplayName("app_user: 경계값 아이디(4자, 소문자+숫자, 20자)는 허용한다")
    void validLoginIdsAreAccepted(String loginId) {
        assertThat(insertUser(loginId, "USER")).isPositive();
    }

    @Test
    @DisplayName("app_user: 같은 아이디는 두 번 등록할 수 없다 (DuplicateKeyException → 공통 409)")
    void loginIdIsUnique() {
        insertUser("dupuser01", "USER");

        assertThatThrownBy(() -> insertUser("dupuser01", "ADMIN")).isInstanceOf(DuplicateKeyException.class);
    }

    // ※ PostgreSQL 은 트랜잭션 안에서 SQL 하나가 실패하면 이후 SQL 을 모두 거부한다(25P02).
    //   테스트마다 트랜잭션이 하나이므로, 실패를 기대하는 SQL 은 테스트당 하나만 둔다.

    @Test
    @DisplayName("app_user: 역할은 ADMIN/USER 만 허용한다")
    void roleIsRestricted() {
        assertThatThrownBy(() -> insertUser("roleuser01", "SUPER"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(CHECK_VIOLATION));
    }

    @Test
    @DisplayName("app_user: 상태는 ACTIVE/LOCKED/DISABLED 만 허용한다")
    void statusIsRestricted() {
        long userId = insertUser("stateuser01", "USER");
        assertThatThrownBy(() -> appJdbc.update("UPDATE app_user SET status = 'DELETED' WHERE user_id = ?", userId))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(CHECK_VIOLATION));
    }

    @Test
    @DisplayName("app_user: 로그인 실패 횟수는 0 이상만 허용한다")
    void failedLoginCountIsNotNegative() {
        long userId = insertUser("failuser01", "USER");
        assertThatThrownBy(() -> appJdbc.update("UPDATE app_user SET failed_login_count = -1 WHERE user_id = ?", userId))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(CHECK_VIOLATION));
    }

    @Test
    @DisplayName("app_user: 사용자 ID 는 DB 가 만든다 (앱이 직접 지정 불가 — IDENTITY ALWAYS)")
    void userIdCannotBeAssignedByApp() {
        assertThatThrownBy(() -> appJdbc.update(
                "INSERT INTO app_user (user_id, login_id, password_hash, user_name, role) VALUES (999, 'manualid', 'h', 'x', 'USER')"))
                .isInstanceOf(DataAccessException.class);
    }

    // ===== password_history =====

    @Test
    @DisplayName("password_history: 있는 사용자에게만 이력을 남길 수 있다 (외래키)")
    void passwordHistoryRequiresExistingUser() {
        long userId = insertUser("histuser01", "USER");

        appJdbc.update("INSERT INTO password_history (user_id, password_hash) VALUES (?, ?)", userId, "{bcrypt}old");
        assertThat(appJdbc.queryForObject("SELECT count(*) FROM password_history WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(1);

        assertThatThrownBy(() -> appJdbc.update(
                "INSERT INTO password_history (user_id, password_hash) VALUES (?, ?)", -1L, "{bcrypt}old"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(FOREIGN_KEY_VIOLATION));
    }

    // ===== login_history =====

    @Test
    @DisplayName("login_history: 앱 계정은 접속기록을 등록·조회할 수 있다 (없는 아이디 시도는 user_id 없이 기록)")
    void appUserCanInsertAndSelectLoginHistory() {
        appJdbc.update("INSERT INTO login_history (user_id, login_id, event_type, fail_reason, client_ip) VALUES (NULL, ?, ?, ?, ?)",
                "nosuchuser", "LOGIN_FAIL", "BAD_CREDENTIALS", "127.0.0.1");

        Integer count = appJdbc.queryForObject(
                "SELECT count(*) FROM login_history WHERE login_id = 'nosuchuser' AND user_id IS NULL", Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("login_history: 앱 계정은 접속기록을 수정할 수 없다 (위변조 방지, ISMS L-3)")
    void appUserCannotUpdateLoginHistory() {
        assertThatThrownBy(() -> appJdbc.update("UPDATE login_history SET client_ip = '10.0.0.1'"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    @Test
    @DisplayName("login_history: 앱 계정은 접속기록을 삭제할 수 없다 (위변조 방지, ISMS L-3)")
    void appUserCannotDeleteLoginHistory() {
        assertThatThrownBy(() -> appJdbc.update("DELETE FROM login_history"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    @Test
    @DisplayName("login_history: 이벤트 종류는 정해진 값만 허용한다")
    void loginHistoryEventTypeIsRestricted() {
        assertThatThrownBy(() -> appJdbc.update(
                "INSERT INTO login_history (login_id, event_type, client_ip) VALUES ('a', 'HACKED', '127.0.0.1')"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(CHECK_VIOLATION));
    }

    @Test
    @DisplayName("login_history: 실패 사유는 정해진 값만 허용한다")
    void loginHistoryFailReasonIsRestricted() {
        assertThatThrownBy(() -> appJdbc.update(
                "INSERT INTO login_history (login_id, event_type, fail_reason, client_ip) VALUES ('a', 'LOGIN_FAIL', 'UNKNOWN', '127.0.0.1')"))
                .satisfies(ex -> assertThat(sqlState(ex)).isEqualTo(CHECK_VIOLATION));
    }

    @Test
    @DisplayName("V2 마이그레이션은 마이그레이션 계정으로 성공 적용되었고, 테이블 3개의 소유자는 mirae_owner 이다")
    void v2AppliedAndOwnedByOwner() {
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());

        assertThat(owner.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '2'", Boolean.class)).isTrue();
        assertThat(owner.queryForList(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'mirae' "
                        + "AND tablename IN ('app_user', 'password_history', 'login_history')", String.class))
                .hasSize(3)
                .containsOnly("mirae_owner");
    }

    /** 앱 계정으로 사용자를 넣고 ID 를 돌려준다. (아이디는 그대로 쓰되 비밀번호 해시는 테스트용 값) */
    private long insertUser(String loginId, String role) {
        return appJdbc.queryForObject(
                "INSERT INTO app_user (login_id, password_hash, user_name, role) VALUES (?, ?, ?, ?) RETURNING user_id",
                Long.class, loginId, "{bcrypt}test-" + UUID.randomUUID(), "테스트", role);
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
