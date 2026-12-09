package com.hairlounge.mirae.domain.receivable;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 미수금·수금 통합 테스트 (T09-01 — docs/menus/M08-receivable.md) — 실제 로그인한 일반 사용자·관리자로
 * 확정 판매 → 미수금 → 수금 등록(일부·초과) → 잔액·선수금 → 내역 → 관리자 삭제 → 잔액 복원 → 감사 로그, 거래처 삭제 차단.
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 데이터를 커밋하므로 테스트마다 <b>고유 상호</b>로 거래처를 만들어
 * 그 상호로만 조회하고, 끝나면 그 거래처의 수금·판매·거래처와 Redis 키를 지운다 (감사 로그는 앱 계정이 지울 수 없어 남는다 — 수금 ID 로 격리).
 * 확정 판매는 판매 흐름 테스트(SalesOrderIntegrationTest)가 따로 확인하므로 여기서는 DB 에 직접 넣는다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class ReceivableIntegrationTest {

    private static final String PASSWORD = "Mirae#2026Erp";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Clock clock;

    private final List<String> redisKeys = new ArrayList<>();
    private final List<Long> customers = new ArrayList<>();
    private Cookie[] user;
    private Cookie[] admin;
    private String name;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        user = cookies(login(createUser(UserRole.USER)));
        admin = cookies(login(createUser(UserRole.ADMIN)));
        name = "미수통합" + UUID.randomUUID().toString().substring(0, 8);
        today = BusinessTime.today(clock);
    }

    @AfterEach
    void cleanUp() {
        for (long customerId : customers) {
            jdbc.update("DELETE FROM receipt WHERE customer_id = ?", customerId);
            jdbc.update("DELETE FROM sales_order WHERE customer_id = ?", customerId);
            jdbc.update("DELETE FROM customer WHERE customer_id = ?", customerId);
        }
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("확정 판매 10만 → 미수금 10만 / 4만 수금 → 6만·최근 수금일 / 7만 더 받으면 선수금 -1만 / 내역 2건·합계 11만 / 관리자 삭제 → 6만 복원")
    void receivableFlow() throws Exception {
        long c = newCustomer(name, "ACTIVE");
        confirmedOrder(c, today.minusDays(3), 100000);
        confirmedOrder(c, today.minusDays(2), 0); // 금액 0 확정 판매도 잔액에 영향 없음
        draftOrder(c, 55000);                     // 임시 저장은 미수금이 아니다

        expectBalance("100000", "0", "100000", null);

        long first = createReceipt(c, today, 40000, "TRANSFER", null);
        expectBalance("100000", "40000", "60000", today.toString());

        long second = createReceipt(c, today, 70000, "CASH", "선입금");
        expectBalance("100000", "110000", "-10000", today.toString());

        mockMvc.perform(get("/api/v1/receipts").param("customerId", String.valueOf(c)).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].receiptId").value(second))
                .andExpect(jsonPath("$.content[0].salonName").value(name))
                .andExpect(jsonPath("$.content[1].receiptId").value(first))
                .andExpect(jsonPath("$.amountTotal").value(110000));

        // 일반 사용자는 삭제할 수 없다 → 그대로
        mockMvc.perform(delete("/api/v1/receipts/" + second).with(csrf()).cookie(user))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        expectBalance("100000", "110000", "-10000", today.toString());

        mockMvc.perform(delete("/api/v1/receipts/" + second).with(csrf()).cookie(admin)).andExpect(status().isNoContent());
        expectBalance("100000", "40000", "60000", today.toString());
        mockMvc.perform(get("/api/v1/receipts/" + second).cookie(user)).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/receipts/" + second).with(csrf()).cookie(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));

        // 감사 로그: 등록·삭제 (403·404 는 기록 없음), 메모 내용은 남지 않는다
        assertThat(audits(first)).containsExactly("CREATE");
        assertThat(audits(second)).containsExactly("CREATE", "DELETE");
        assertThat(jdbc.queryForList("SELECT detail::text FROM audit_log WHERE target_type = 'RECEIPT' AND target_id = ?", String.class, second))
                .allSatisfy(detail -> assertThat(detail).contains(name).contains("70000").contains("CASH").doesNotContain("선입금"));
        assertThat(jdbc.queryForObject("SELECT detail #>> '{hasMemo}' FROM audit_log WHERE target_type = 'RECEIPT' AND target_id = ? AND action = 'CREATE'",
                String.class, second)).isEqualTo("true");
    }

    @Test
    @DisplayName("기준일: 어제 기준이면 오늘 수금·오늘 판매는 빠진다 / '잔액 있는 거래처만' 끄면 정산 끝난 거래처도 보인다")
    void asOfAndOnlyOutstanding() throws Exception {
        long c = newCustomer(name, "ACTIVE");
        confirmedOrder(c, today.minusDays(1), 30000);
        confirmedOrder(c, today, 5000);
        createReceipt(c, today, 35000, "CARD", null);

        mockMvc.perform(get("/api/v1/receivables").param("keyword", name).param("asOf", today.minusDays(1).toString()).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value(today.minusDays(1).toString()))
                .andExpect(jsonPath("$.content[0].salesTotal").value(30000))
                .andExpect(jsonPath("$.content[0].receiptTotal").value(0))
                .andExpect(jsonPath("$.content[0].outstanding").value(30000));

        // 오늘 기준 잔액 0 → 기본(잔액 있는 거래처만)에서는 빠지고, 조건을 끄면 보인다
        mockMvc.perform(get("/api/v1/receivables").param("keyword", name).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.outstandingTotal").value(0));
        mockMvc.perform(get("/api/v1/receivables").param("keyword", name).param("onlyOutstanding", "false").cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].outstanding").value(0));
    }

    @Test
    @DisplayName("등록 규칙: 내일 날짜 400(receiptDate) / 삭제된 거래처 404 / 거래중지 거래처는 201 — 거절된 요청은 저장되지 않는다")
    void createRules() throws Exception {
        long c = newCustomer(name, "ACTIVE");
        receipt(c, today.plusDays(1), 1000, "CASH")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("receiptDate"));

        long deleted = newCustomer(name + " 삭제", "ACTIVE");
        jdbc.update("UPDATE customer SET is_deleted = TRUE, deleted_at = now() WHERE customer_id = ?", deleted);
        receipt(deleted, today, 1000, "CASH")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));

        long inactive = newCustomer(name + " 중지", "INACTIVE");
        createReceipt(inactive, today, 1000, "ETC", null);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM receipt WHERE customer_id IN (?, ?)", Long.class, c, deleted)).isZero();
    }

    @Test
    @DisplayName("거래처 삭제: 수금 기록이 있으면 409 CUSTOMER_HAS_RECEIPTS, 수금을 삭제(오입력 정정)하면 거래처 삭제 가능 204")
    void customerDeleteBlockedByReceipts() throws Exception {
        long c = newCustomer(name, "ACTIVE");
        long receiptId = createReceipt(c, today, 1000, "CASH", null);

        mockMvc.perform(delete("/api/v1/customers/" + c).with(csrf()).cookie(admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_RECEIPTS"));
        assertThat(jdbc.queryForObject("SELECT is_deleted FROM customer WHERE customer_id = ?", Boolean.class, c)).isFalse();

        mockMvc.perform(delete("/api/v1/receipts/" + receiptId).with(csrf()).cookie(admin)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/customers/" + c).with(csrf()).cookie(admin)).andExpect(status().isNoContent());
    }

    // ===== 도우미 =====

    private void expectBalance(String sales, String received, String outstanding, String lastReceiptDate) throws Exception {
        ResultActions result = mockMvc.perform(get("/api/v1/receivables").param("keyword", name).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].salesTotal").value(Long.parseLong(sales)))
                .andExpect(jsonPath("$.content[0].receiptTotal").value(Long.parseLong(received)))
                .andExpect(jsonPath("$.content[0].outstanding").value(Long.parseLong(outstanding)))
                .andExpect(jsonPath("$.outstandingTotal").value(Long.parseLong(outstanding)));
        if (lastReceiptDate == null) {
            result.andExpect(jsonPath("$.content[0].lastReceiptDate").doesNotExist());
        } else {
            result.andExpect(jsonPath("$.content[0].lastReceiptDate").value(lastReceiptDate));
        }
    }

    /** 일반 사용자로 수금 등록 → 201 + Location 확인 → 수금 ID */
    private long createReceipt(long customerId, LocalDate date, int amount, String method, String memo) throws Exception {
        MvcResult r = receipt(customerId, date, amount, method, memo).andExpect(status().isCreated()).andReturn();
        long id = ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.receiptId")).longValue();
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/receipts/" + id);
        return id;
    }

    private ResultActions receipt(long customerId, LocalDate date, int amount, String method) throws Exception {
        return receipt(customerId, date, amount, method, null);
    }

    private ResultActions receipt(long customerId, LocalDate date, int amount, String method, String memo) throws Exception {
        String body = "{\"customerId\":%d,\"receiptDate\":\"%s\",\"amount\":%d,\"method\":\"%s\"%s}"
                .formatted(customerId, date, amount, method, memo == null ? "" : ",\"memo\":\"" + memo + "\"");
        return mockMvc.perform(post("/api/v1/receipts").with(csrf()).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** 이 수금의 감사 로그 행위 (기록 순) */
    private List<String> audits(long receiptId) {
        return jdbc.queryForList("SELECT action FROM audit_log WHERE target_type = 'RECEIPT' AND target_id = ? ORDER BY audit_id",
                String.class, receiptId);
    }

    private void confirmedOrder(long customerId, LocalDate date, int total) {
        jdbc.update("INSERT INTO sales_order (order_no, customer_id, order_date, status, total_amount, supply_amount, vat_amount, confirmed_at) "
                + "VALUES (?, ?, ?, 'CONFIRMED', ?, ?, 0, now())", randomOrderNo(), customerId, date, total, total);
    }

    private void draftOrder(long customerId, int total) {
        jdbc.update("INSERT INTO sales_order (order_no, customer_id, order_date, total_amount, supply_amount, vat_amount) "
                + "VALUES (?, ?, ?, ?, ?, 0)", randomOrderNo(), customerId, today, total, total);
    }

    private long newCustomer(String salonName, String status) {
        long id = jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name, status) VALUES (?, ?, ?) RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)), salonName, status);
        customers.add(id);
        return id;
    }

    private static String randomOrderNo() {
        return "SO-21991229-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999));
    }

    private String createUser(UserRole role) {
        String loginId = "rv" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "수금테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId) throws Exception {
        String ip = "rv-" + UUID.randomUUID();
        redisKeys.add("auth:login-rate:" + ip);
        ResultActions result = mockMvc.perform(post("/api/v1/auth/sessions").with(csrf()).with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isCreated());
        Cookie at = result.andReturn().getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        redisKeys.add("auth:session:" + jwtProvider.parse(at.getValue()).sessionId());
        return result;
    }

    private static Cookie[] cookies(ResultActions login) {
        MvcResult r = login.andReturn();
        return new Cookie[]{r.getResponse().getCookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE),
                r.getResponse().getCookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE)};
    }
}
