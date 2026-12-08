package com.hairlounge.mirae.global.audit;

import com.hairlounge.mirae.support.db.EmbeddedPostgresTestDatabase;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link AuditLogger} 실제 DB 테스트 — 같은 트랜잭션 기록(롤백되면 함께 사라짐)·별도 트랜잭션 기록(바깥이 롤백돼도 남음)·
 * 트랜잭션 밖 호출 거절·저장 모양(JSONB, 아이디 스냅샷, IP). (T08-01, 명세: docs/tables/audit_log.md)
 *
 * <p>앱 실행 계정으로 기록하고, 테스트가 커밋한 기록은 끝나면 소유자 계정으로 지운다 (앱 계정은 감사 로그를 지울 수 없음 — V7).
 * 테스트 기록은 행위자 ID 를 실제로 없는 큰 무작위 값으로 써서 다른 테스트와 섞이지 않게 한다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
@Import(AuditLogger.class)
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
class AuditLoggerTest {

    @Autowired
    private AuditLogger auditLogger;
    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    /** 이 테스트만의 행위자 ID (실제 사용자와 겹치지 않는 큰 값) */
    private final long actorId = 9_000_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000_000L);

    @AfterEach
    void cleanUp() {
        RequestContextHolder.resetRequestAttributes();
        new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource())
                .update("DELETE FROM mirae.audit_log WHERE user_id = ?", actorId);   // 소유자 계정 연결은 스키마 이름을 붙인다
    }

    @Test
    @DisplayName("같은 트랜잭션 기록: JSONB 객체로 저장(날짜·금액·enum), 요청 IP, 없는 사용자의 아이디 스냅샷은 비움")
    void recordStoresJson() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.0.15");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.SALES_ORDER, 77L, AuditChanges.create()
                .target("orderNo", "SO-20261208-0001")
                .change("orderDate", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8))
                .change("totalAmount", new BigDecimal("1000"), new BigDecimal("3000"))
                .value("status", AuditAction.CONFIRM));

        Map<String, Object> row = appJdbc.queryForMap("SELECT action, target_type, target_id, login_id, client_ip, "
                + "jsonb_typeof(detail) AS kind, detail #>> '{target,orderNo}' AS order_no, "
                + "detail #>> '{changes,orderDate,after}' AS after_date, detail #>> '{changes,totalAmount,after}' AS after_total, "
                + "detail ->> 'status' AS status FROM audit_log WHERE user_id = ?", actorId);
        assertThat(row).containsEntry("action", "UPDATE").containsEntry("target_type", "SALES_ORDER").containsEntry("target_id", 77L)
                .containsEntry("client_ip", "192.168.0.15").containsEntry("kind", "object")
                .containsEntry("order_no", "SO-20261208-0001").containsEntry("after_date", "2026-12-08")
                .containsEntry("after_total", "3000").containsEntry("status", "CONFIRM");
        assertThat(row.get("login_id")).as("없는 사용자 ID — 스냅샷 없음").isNull();
    }

    @Test
    @DisplayName("아이디 스냅샷: 행위자 ID 의 현재 아이디를 함께 저장 / 상세가 없으면 detail NULL / 요청 밖이면 IP NULL")
    void loginIdSnapshotAndNulls() {
        long userId = appJdbc.queryForObject("INSERT INTO app_user (login_id, password_hash, user_name, role) "
                + "VALUES (?, '{bcrypt}x', '감사', 'USER') RETURNING user_id", Long.class, "au" + UUID.randomUUID().toString().substring(0, 8));
        String loginId = appJdbc.queryForObject("SELECT login_id FROM app_user WHERE user_id = ?", String.class, userId);

        auditLogger.record(userId, AuditAction.CHANGE_PASSWORD, AuditTargetType.USER, userId, null);

        Map<String, Object> row = appJdbc.queryForMap("SELECT login_id, detail, client_ip FROM audit_log WHERE user_id = ?", userId);
        assertThat(row.get("login_id")).isEqualTo(loginId);
        assertThat(row.get("detail")).isNull();
        assertThat(row.get("client_ip")).isNull();
    }

    @Test
    @DisplayName("IP 는 45자까지만 저장한다 (칸 길이 초과로 업무가 실패하지 않게)")
    void clientIpTruncated() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("x".repeat(60));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.SALES_ORDER, 1L, null);

        assertThat(appJdbc.queryForObject("SELECT client_ip FROM audit_log WHERE user_id = ?", String.class, actorId))
                .hasSize(AuditLogger.CLIENT_IP_MAX);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("같은 트랜잭션 기록: 업무가 롤백되면 기록도 함께 사라진다 / 트랜잭션 밖에서 부르면 거절(MANDATORY)")
    void recordFollowsBusinessTransaction() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            auditLogger.record(actorId, AuditAction.CONFIRM, AuditTargetType.SALES_ORDER, 1L, null);
            status.setRollbackOnly();   // 업무 실패 흉내
        });
        assertThat(count()).isZero();

        assertThatThrownBy(() -> auditLogger.record(actorId, AuditAction.CONFIRM, AuditTargetType.SALES_ORDER, 1L, null))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(count()).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("별도 트랜잭션 기록: 읽기 전용 조회 안에서도 기록되고, 바깥 트랜잭션이 롤백돼도 남는다")
    void recordSeparatelyCommitsOnItsOwn() {
        TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);
        readOnly.executeWithoutResult(status -> {
            auditLogger.recordSeparately(actorId, AuditAction.VIEW_PERSONAL_INFO, AuditTargetType.CUSTOMER, 5L,
                    AuditChanges.create().value("fields", List.of("ownerPhone")));
            status.setRollbackOnly();
        });

        assertThat(count()).isOne();
        assertThat(appJdbc.queryForObject("SELECT detail -> 'fields' ->> 0 FROM audit_log WHERE user_id = ?", String.class, actorId))
                .isEqualTo("ownerPhone");
    }

    private int count() {
        return appJdbc.queryForObject("SELECT count(*) FROM audit_log WHERE user_id = ?", Integer.class, actorId);
    }
}
