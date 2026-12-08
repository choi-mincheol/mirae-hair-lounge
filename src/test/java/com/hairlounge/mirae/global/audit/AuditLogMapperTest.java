package com.hairlounge.mirae.global.audit;

import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * {@link AuditLogMapper} 조회 테스트 (실제 DB) — 기간 경계·필터·최신순·건수·행위자 이름. (T08-02)
 *
 * <p>DB 는 테스트 클래스 간 공유되므로 내 기록만 보이게 아주 먼 미래 날짜(2091년)와 고유 아이디를 쓴다 (S-033).
 * 기록은 앱 계정으로 직접 넣고(발생 일시 지정), 테스트가 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class AuditLogMapperTest {

    private static final LocalDate DAY = LocalDate.of(2091, 3, 10);

    @Autowired
    private AuditLogMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String loginId;
    private long userId;

    @BeforeEach
    void setUp() {
        loginId = "al" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        userId = jdbc.queryForObject("INSERT INTO app_user (login_id, password_hash, user_name, role) "
                + "VALUES (?, '{bcrypt}x', '감사담당', 'ADMIN') RETURNING user_id", Long.class, loginId);
    }

    @Test
    @DisplayName("기간: [시작일 00:00, 종료일 다음 날 00:00) 한국 시간 — 시작 시각 포함, 끝 시각 제외")
    void periodBoundaries() {
        insert(at(DAY, 0, 0), "CREATE", "USER", 1L, null);                 // 시작 시각 → 포함
        insert(at(DAY, 23, 59), "UPDATE", "USER", 1L, null);               // 종료일 끝 → 포함
        insert(at(DAY.plusDays(1), 0, 0), "DELETE", "USER", 1L, null);     // 다음 날 00:00 → 제외
        insert(at(DAY, 0, 0).minusSeconds(1), "CONFIRM", "USER", 1L, null); // 전날 23:59:59 → 제외

        List<AuditLogRow> rows = mapper.search(cond(null, null, null), 20, 0);

        assertThat(rows).extracting(AuditLogRow::action).containsExactly(AuditAction.UPDATE, AuditAction.CREATE);
        assertThat(mapper.count(cond(null, null, null))).isEqualTo(2);
    }

    @Test
    @DisplayName("최신순(같은 시각이면 나중 기록 먼저), 행위자 아이디·지금 이름, 상세는 JSON 문자열, 페이지(LIMIT·OFFSET)")
    void orderAndColumns() {
        insert(at(DAY, 9, 0), "CREATE", "SALES_ORDER", 11L, "{\"target\": {\"orderNo\": \"SO-1\"}}");
        insert(at(DAY, 10, 0), "UPDATE", "SALES_ORDER", 11L, null);
        insert(at(DAY, 10, 0), "DELETE", "SALES_ORDER", 11L, null);

        List<AuditLogRow> rows = mapper.search(cond(null, null, null), 20, 0);

        assertThat(rows).extracting(AuditLogRow::action, AuditLogRow::loginId, AuditLogRow::userName, AuditLogRow::userId)
                .containsExactly(tuple(AuditAction.DELETE, loginId, "감사담당", userId),
                        tuple(AuditAction.UPDATE, loginId, "감사담당", userId),
                        tuple(AuditAction.CREATE, loginId, "감사담당", userId));
        assertThat(rows.get(2).detail()).contains("\"orderNo\"").contains("SO-1");
        assertThat(rows.get(2).targetType()).isEqualTo(AuditTargetType.SALES_ORDER);
        assertThat(rows.get(2).targetId()).isEqualTo(11L);
        assertThat(rows.get(2).clientIp()).isEqualTo("10.0.0.7");
        assertThat(mapper.search(cond(null, null, null), 1, 1)).extracting(AuditLogRow::action).containsExactly(AuditAction.UPDATE);
    }

    @Test
    @DisplayName("필터: 아이디는 정확히 일치(앞부분만 같으면 안 나옴), 행위, 대상 종류 + 대상 ID")
    void filters() {
        insert(at(DAY, 9, 0), "CHANGE_ROLE", "USER", 21L, null);
        insert(at(DAY, 9, 1), "VIEW_PERSONAL_INFO", "CUSTOMER", 31L, null);
        insert(at(DAY, 9, 2), "VIEW_PERSONAL_INFO", "CUSTOMER", 32L, null);

        assertThat(mapper.count(cond(loginId.substring(0, 6), null, null))).as("앞부분만 같은 아이디").isZero();
        assertThat(mapper.search(new AuditLogSearchCondition(from(), to(), loginId, AuditAction.VIEW_PERSONAL_INFO, null, null), 20, 0))
                .extracting(AuditLogRow::targetId).containsExactly(32L, 31L);
        assertThat(mapper.search(new AuditLogSearchCondition(from(), to(), loginId, null, AuditTargetType.CUSTOMER, 31L), 20, 0))
                .extracting(AuditLogRow::targetId).containsExactly(31L);
        assertThat(mapper.count(new AuditLogSearchCondition(from(), to(), loginId, null, AuditTargetType.USER, null))).isOne();
    }

    @Test
    @DisplayName("행위자 사용자가 없으면(시스템 작업·없는 ID) 이름은 null 이고 기록은 그대로 나온다")
    void missingUser() {
        jdbc.update("INSERT INTO audit_log (user_id, login_id, action, target_type, created_at) VALUES (NULL, ?, 'PURGE_LOG', 'AUDIT_LOG', ?)",
                loginId, at(DAY, 3, 0));

        assertThat(mapper.search(cond(null, null, null), 20, 0))
                .extracting(AuditLogRow::userId, AuditLogRow::userName, AuditLogRow::action)
                .containsExactly(tuple(null, null, AuditAction.PURGE_LOG));
    }

    /** 이 테스트의 아이디 + 2091-03-10 하루 + 주어진 조건 */
    private AuditLogSearchCondition cond(String login, AuditAction action, AuditTargetType type) {
        return new AuditLogSearchCondition(from(), to(), login == null ? loginId : login, action, type, null);
    }

    private static OffsetDateTime from() {
        return BusinessTime.startOf(DAY);
    }

    private static OffsetDateTime to() {
        return BusinessTime.startOf(DAY.plusDays(1));
    }

    private static OffsetDateTime at(LocalDate date, int hour, int minute) {
        return BusinessTime.startOf(date).plusHours(hour).plusMinutes(minute);
    }

    private void insert(OffsetDateTime createdAt, String action, String targetType, Long targetId, String detail) {
        jdbc.update("INSERT INTO audit_log (user_id, login_id, action, target_type, target_id, detail, client_ip, created_at) "
                + "VALUES (?, ?, ?, ?, ?, CAST(? AS JSONB), '10.0.0.7', ?)", userId, loginId, action, targetType, targetId, detail, createdAt);
    }
}
