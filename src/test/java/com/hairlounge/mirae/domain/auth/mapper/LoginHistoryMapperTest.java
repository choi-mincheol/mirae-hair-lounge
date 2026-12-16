package com.hairlounge.mirae.domain.auth.mapper;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link LoginHistoryMapper} 테스트. (T01-08, 실제 PostgreSQL 18 — 각 테스트는 끝나면 롤백)
 *
 * <p>앱 계정의 수정·삭제 불가(위변조 방지)는 {@code UserSchemaTest} 에서 검증한다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class LoginHistoryMapperTest {

    @Autowired
    private LoginHistoryMapper mapper;
    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("모든 칼럼이 저장되고 발생 일시는 DB 기본값으로 채워진다")
    void insertStoresAllColumns() {
        int inserted = mapper.insert(42L, "mapper01", LoginEventType.LOGIN_FAIL, LoginFailReason.BAD_CREDENTIALS,
                "192.168.0.10", "Chrome/1");

        Map<String, Object> row = new JdbcTemplate(dataSource).queryForMap(
                "SELECT * FROM login_history WHERE login_id = 'mapper01'");
        assertThat(inserted).isEqualTo(1);
        assertThat(row).containsEntry("user_id", 42L)
                .containsEntry("event_type", "LOGIN_FAIL")
                .containsEntry("fail_reason", "BAD_CREDENTIALS")
                .containsEntry("client_ip", "192.168.0.10")
                .containsEntry("user_agent", "Chrome/1");
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    @DisplayName("없는 아이디 시도: 사용자 ID·실패 사유·브라우저 정보 없이도 저장된다")
    void insertWithNulls() {
        mapper.insert(null, "mapper02", LoginEventType.LOGOUT, null, "::1", null);

        Integer count = new JdbcTemplate(dataSource).queryForObject(
                "SELECT count(*) FROM login_history WHERE login_id = 'mapper02' AND user_id IS NULL AND fail_reason IS NULL",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("Java enum 값이 모두 DB CHECK 제약에 허용된다 (enum 과 제약이 어긋나면 실패)")
    void allEnumValuesAcceptedByDb() {
        for (LoginEventType type : LoginEventType.values()) {
            mapper.insert(1L, "enum-" + type.name().toLowerCase(), type, null, "127.0.0.1", null);
        }
        for (LoginFailReason reason : LoginFailReason.values()) {
            mapper.insert(1L, "reason-" + reason.name().toLowerCase(), LoginEventType.LOGIN_FAIL, reason, "127.0.0.1", null);
        }

        Integer count = new JdbcTemplate(dataSource).queryForObject(
                "SELECT count(*) FROM login_history WHERE login_id LIKE 'enum-%' OR login_id LIKE 'reason-%'", Integer.class);
        assertThat(count).isEqualTo(LoginEventType.values().length + LoginFailReason.values().length);
    }

    @Test
    @DisplayName("V9: 없어진 이벤트 TOKEN_REUSE(Refresh Token 재사용 — JWT 시절)는 DB 가 거부한다 (T11-01)")
    void removedTokenReuseEventRejected() {
        assertThatThrownBy(() -> history(null, unique("tr"), "TOKEN_REUSE", null, "10.0.0.9", at(9, 3)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_login_history_event_type");
    }

    // ===== 조회 (T08-02b) — 공유 DB 라 아주 먼 미래(2092년)와 고유 아이디로 내 기록만 =====

    private static final java.time.LocalDate DAY = java.time.LocalDate.of(2092, 5, 20);

    @Test
    @DisplayName("조회: [시작일 00:00, 종료일 다음 날 00:00) 한국 시간, 최신순(같은 시각 큰 ID 먼저), 지금 사용자 이름, 페이지")
    void searchPeriodOrderAndName() {
        String id = unique("ls");
        long userId = newUser(id);
        history(userId, id, "LOGIN_SUCCESS", null, "10.0.0.1", at(0, 0));
        history(userId, id, "LOGOUT", null, "10.0.0.1", at(23, 59));
        history(userId, id, "LOGIN_FAIL", "BAD_CREDENTIALS", "10.0.0.1", at(23, 59));
        history(userId, id, "LOGIN_SUCCESS", null, "10.0.0.1", at(24, 0));               // 다음 날 00:00 → 제외
        history(userId, id, "LOGIN_SUCCESS", null, "10.0.0.1", at(0, 0).minusSeconds(1)); // 전날 → 제외

        LoginHistorySearchCondition cond = new LoginHistorySearchCondition(at(0, 0), at(24, 0), id, null, null);
        java.util.List<LoginHistoryRow> rows = mapper.search(cond, 20, 0);

        assertThat(rows).extracting(LoginHistoryRow::eventType)
                .containsExactly(LoginEventType.LOGIN_FAIL, LoginEventType.LOGOUT, LoginEventType.LOGIN_SUCCESS);
        assertThat(rows.getFirst().failReason()).isEqualTo(LoginFailReason.BAD_CREDENTIALS);
        assertThat(rows.getFirst().userName()).isEqualTo("접속담당");
        assertThat(rows.getFirst().userId()).isEqualTo(userId);
        assertThat(rows.getFirst().userAgent()).isEqualTo("Mozilla/5.0 test");
        assertThat(mapper.count(cond)).isEqualTo(3);
        assertThat(mapper.search(cond, 1, 1)).extracting(LoginHistoryRow::eventType).containsExactly(LoginEventType.LOGOUT);
        assertThat(rows.getFirst().toString()).doesNotContain(id);
    }

    @Test
    @DisplayName("조회 필터: 아이디 정확히 일치(앞부분만 같으면 0), 이벤트, IP 정확히 일치 / 없는 아이디 시도는 이름 없음")
    void searchFilters() {
        String id = unique("lf");
        history(null, id, "LOGIN_FAIL", "BAD_CREDENTIALS", "10.0.0.2", at(9, 0));
        history(null, id, "LOGIN_FAIL", "RATE_LIMITED", "10.0.0.3", at(9, 1));
        history(null, id, "LOGOUT", null, "10.0.0.3", at(9, 2));

        assertThat(mapper.count(new LoginHistorySearchCondition(at(0, 0), at(24, 0), id.substring(0, 6), null, null))).isZero();
        assertThat(mapper.count(new LoginHistorySearchCondition(at(0, 0), at(24, 0), id, LoginEventType.LOGIN_FAIL, null))).isEqualTo(2);
        assertThat(mapper.search(new LoginHistorySearchCondition(at(0, 0), at(24, 0), id, null, "10.0.0.3"), 20, 0))
                .extracting(LoginHistoryRow::eventType).containsExactly(LoginEventType.LOGOUT, LoginEventType.LOGIN_FAIL);
        assertThat(mapper.search(new LoginHistorySearchCondition(at(0, 0), at(24, 0), id, null, null), 20, 0))
                .allSatisfy(r -> assertThat(r.userName()).isNull());
    }

    @Test
    @DisplayName("반복 실패: 기간 안 실패가 기준 이상인 아이디만, 실패 많은 순 — 실패 수·IP 수·처음/마지막 실패·잠금·등록 여부 (기간 밖 실패는 세지 않음)")
    void repeatedFailures() {
        String many = unique("rm");
        long userId = newUser(many);
        for (int i = 0; i < 6; i++) {
            history(userId, many, "LOGIN_FAIL", "BAD_CREDENTIALS", i < 3 ? "10.1.0.1" : "10.1.0.2", at(10, i));
        }
        history(userId, many, "ACCOUNT_LOCKED", null, "10.1.0.2", at(10, 6));
        String unknown = unique("ru");
        for (int i = 0; i < 5; i++) {
            history(null, unknown, "LOGIN_FAIL", "BAD_CREDENTIALS", "10.1.0.9", at(11, i));
        }
        String few = unique("rf");
        for (int i = 0; i < 4; i++) {
            history(null, few, "LOGIN_FAIL", "BAD_CREDENTIALS", "10.1.0.8", at(12, i));
        }
        history(null, few, "LOGIN_FAIL", "BAD_CREDENTIALS", "10.1.0.8", at(24, 30));   // 다음 날 → 세지 않음

        java.util.List<com.hairlounge.mirae.domain.auth.dto.RepeatedLoginFailureResponse> rows =
                mapper.repeatedFailures(at(0, 0), at(24, 0), 5, 100).stream()
                        .filter(r -> java.util.Set.of(many, unknown, few).contains(r.loginId())).toList();

        assertThat(rows).extracting(r -> r.loginId(), r -> r.registered(), r -> r.failCount(), r -> r.ipCount(), r -> r.locked())
                .containsExactly(org.assertj.core.api.Assertions.tuple(many, true, 6L, 2L, true),
                        org.assertj.core.api.Assertions.tuple(unknown, false, 5L, 1L, false));
        assertThat(rows.getFirst().firstFailedAt().toInstant()).isEqualTo(at(10, 0).toInstant());
        assertThat(rows.getFirst().lastFailedAt().toInstant()).isEqualTo(at(10, 5).toInstant());
        assertThat(rows.get(1).toString()).doesNotContain(unknown);
    }

    private static String unique(String prefix) {
        return prefix + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    /** 2092-05-20 한국 시간 hour:minute (24:00 = 다음 날 00:00) */
    private static java.time.OffsetDateTime at(int hour, int minute) {
        return com.hairlounge.mirae.global.common.BusinessTime.startOf(DAY).plusHours(hour).plusMinutes(minute);
    }

    private long newUser(String loginId) {
        return new JdbcTemplate(dataSource).queryForObject("INSERT INTO app_user (login_id, password_hash, user_name, role) "
                + "VALUES (?, '{bcrypt}x', '접속담당', 'USER') RETURNING user_id", Long.class, loginId);
    }

    private void history(Long userId, String loginId, String eventType, String failReason, String ip, java.time.OffsetDateTime at) {
        new JdbcTemplate(dataSource).update("INSERT INTO login_history (user_id, login_id, event_type, fail_reason, client_ip, user_agent, created_at) "
                + "VALUES (?, ?, ?, ?, ?, 'Mozilla/5.0 test', ?)", userId, loginId, eventType, failReason, ip, at);
    }
}
