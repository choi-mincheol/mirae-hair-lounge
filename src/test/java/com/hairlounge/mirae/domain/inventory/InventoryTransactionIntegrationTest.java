package com.hairlounge.mirae.domain.inventory;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 입고·조정 통합 테스트 — 실제 로그인·DB 로 입고/조정 등록, 권한, 재고 부족, 삭제 연동, <b>동시 입고·감소</b> (T05-02, M06 시나리오 1~5),
 * 이력 조회 — 등록 응답의 Location 따라가기, 목록 최신순·기간·삭제 옵션 이력 (T05-03).
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 재고 이력은 앱 계정이 지울 수 없으므로(V5),
 * 이력이 걸린 상품·옵션도 지울 수 없다(FK) → 테스트마다 <b>전용 카테고리·고유 코드</b>로 격리하고 DB 데이터는 남긴다
 * (빌드마다 새로 뜨는 embedded DB 라 빌드가 끝나면 사라진다). Redis 키만 지운다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class InventoryTransactionIntegrationTest {

    private static final String PASSWORD = "Mirae#2026Erp";
    private static final String URL = "/api/v1/inventory-transactions";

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
    private InventoryCommandService commandService;

    private final List<String> redisKeys = new ArrayList<>();
    private long adminId;
    private long userId;
    private Cookie[] admin;
    private Cookie[] user;
    private long categoryId;

    @BeforeEach
    void setUp() throws Exception {
        adminId = createUser(UserRole.ADMIN);
        userId = createUser(UserRole.USER);
        admin = cookies(login(adminId));
        user = cookies(login(userId));
        categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name, sort_order) "
                + "VALUES (?, ?, 0) RETURNING category_id", Long.class, randomCategoryCode(), "입고조정통합" + UUID.randomUUID());
    }

    @AfterEach
    void cleanUp() {
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("입고 20 (일반 사용자) → 201·Location, 현재고 20·최근 입고일, 이력 1건(변동 후 20·MANUAL·처리자·매입처) → 현황에도 반영 / 판매중지 옵션도 입고 (시나리오 1) / 감사 로그 CREATE (T08-01b)")
    void inbound() throws Exception {
        List<Long> skus = createProduct(2);
        long skuId = skus.get(0);

        MvcResult created = record(user, "{\"skuId\":%d,\"txnType\":\"INBOUND\",\"quantity\":20,\"supplierName\":\"OO상사\",\"memo\":\"12월 입고\"}"
                .formatted(skuId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityAfter").value(20))
                .andReturn();
        long txnId = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.txnId")).longValue();
        assertThat(created.getResponse().getHeader("Location")).isEqualTo(URL + "/" + txnId);

        Map<String, Object> txn = jdbc.queryForMap("SELECT sku_id, txn_type, quantity, quantity_after, ref_type, supplier_name, memo, created_by "
                + "FROM inventory_transaction WHERE txn_id = ?", txnId);
        assertThat(txn).containsEntry("sku_id", skuId).containsEntry("txn_type", "INBOUND").containsEntry("quantity", 20)
                .containsEntry("quantity_after", 20).containsEntry("ref_type", "MANUAL").containsEntry("supplier_name", "OO상사")
                .containsEntry("memo", "12월 입고").containsEntry("created_by", userId);
        assertThat(txnCount(skuId)).isEqualTo(1);
        mockMvc.perform(get("/api/v1/inventories/" + skuId).cookie(user))
                .andExpect(jsonPath("$.quantity").value(20))
                .andExpect(jsonPath("$.lastInboundAt").exists());

        // 감사 로그 (T08-01b): 입고 = CREATE · INVENTORY(대상 ID = 옵션) 한 줄, 처리자·재고 전→후·이력 번호, 메모는 내용 없이 있음만
        Map<String, Object> audit = jdbc.queryForMap("SELECT action, user_id, detail::text AS detail, "
                + "detail #>> '{changes,quantity,before}' || '→' || (detail #>> '{changes,quantity,after}') AS quantity, "
                + "(detail ->> 'txnId')::bigint AS txn_id FROM audit_log WHERE target_type = 'INVENTORY' AND target_id = ?", skuId);
        assertThat(audit).containsEntry("action", "CREATE").containsEntry("user_id", userId).containsEntry("quantity", "0→20")
                .containsEntry("txn_id", txnId);
        assertThat((String) audit.get("detail")).contains("\"supplierName\": \"OO상사\"").contains("\"hasMemo\": true")
                .doesNotContain("12월 입고");

        // 판매중지 옵션도 입고할 수 있다 (F-INV-02)
        long stopped = skus.get(1);
        mockMvc.perform(patch("/api/v1/products/" + productIdOf(stopped) + "/skus/" + stopped).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"STOPPED\"}"))
                .andExpect(status().isOk());
        record(user, inbound(stopped, 3)).andExpect(status().isCreated()).andExpect(jsonPath("$.quantityAfter").value(3));
    }

    @Test
    @DisplayName("조정: 일반 사용자 403(재고·이력 그대로) / 관리자 초과 감소 409(재고 그대로) / 관리자 감소·증가 반영(사유 저장, 최근 입고일 그대로) / 판매 유형·사유 없음 400 (시나리오 2·3·4) / 감사 로그 ADJUST, 거절은 기록 없음 (T08-01b)")
    void adjustments() throws Exception {
        long skuId = createProduct(1).get(0);
        record(user, inbound(skuId, 10)).andExpect(status().isCreated());
        Object lastInbound = jdbc.queryForObject("SELECT last_inbound_at FROM inventory WHERE sku_id = ?", Object.class, skuId);

        record(user, "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":1,\"reasonCode\":\"DAMAGED\"}".formatted(skuId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        record(admin, "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":11,\"reasonCode\":\"LOST\"}".formatted(skuId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.detail").value(containsString("현재고(10개)")));
        record(admin, "{\"skuId\":%d,\"txnType\":\"SALE_OUT\",\"quantity\":1}".formatted(skuId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("txnType"));
        record(admin, "{\"skuId\":%d,\"txnType\":\"ADJUST_IN\",\"quantity\":1}".formatted(skuId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reasonCode"));
        assertThat(quantity(skuId)).as("거절된 요청은 재고를 바꾸지 않는다").isEqualTo(10);
        assertThat(txnCount(skuId)).as("거절된 요청은 이력을 남기지 않는다").isEqualTo(1);

        record(admin, "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":10,\"reasonCode\":\"DAMAGED\"}".formatted(skuId))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.quantityAfter").value(0));
        record(admin, "{\"skuId\":%d,\"txnType\":\"ADJUST_IN\",\"quantity\":2,\"reasonCode\":\"STOCKTAKE\"}".formatted(skuId))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.quantityAfter").value(2));
        assertThat(jdbc.queryForList("SELECT reason_code FROM inventory_transaction WHERE sku_id = ? ORDER BY txn_id", String.class, skuId))
                .containsExactly(null, "DAMAGED", "STOCKTAKE");
        assertThat(jdbc.queryForObject("SELECT last_inbound_at FROM inventory WHERE sku_id = ?", Object.class, skuId))
                .as("조정은 최근 입고일을 바꾸지 않는다").isEqualTo(lastInbound);

        // 감사 로그 (T08-01b): 입고 CREATE + 조정 ADJUST 두 줄 — 403·409·400 은 기록 없음(재고 부족 409 는 롤백), 사유·재고 전→후
        assertThat(jdbc.queryForList("SELECT action || ':' || coalesce(detail ->> 'reasonCode', '-') || ':' "
                + "|| (detail #>> '{changes,quantity,before}') || '→' || (detail #>> '{changes,quantity,after}') "
                + "FROM audit_log WHERE target_type = 'INVENTORY' AND target_id = ? ORDER BY audit_id", String.class, skuId))
                .containsExactly("CREATE:-:0→10", "ADJUST:DAMAGED:10→0", "ADJUST:STOCKTAKE:0→2");
    }

    @Test
    @DisplayName("삭제 연동: 입고된 옵션 삭제 409 → 조정으로 0 → 삭제 204 → 삭제된 옵션 입고 404 (이력은 남는다)")
    void deletedSku() throws Exception {
        List<Long> skus = createProduct(2);
        long skuId = skus.get(1);
        long productId = productIdOf(skuId);
        record(user, inbound(skuId, 4)).andExpect(status().isCreated());

        mockMvc.perform(delete("/api/v1/products/" + productId + "/skus/" + skuId).with(csrf()).cookie(admin))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_HAS_STOCK"));
        record(admin, "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":4,\"reasonCode\":\"ETC\"}".formatted(skuId))
                .andExpect(status().isCreated());
        mockMvc.perform(delete("/api/v1/products/" + productId + "/skus/" + skuId).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());

        record(user, inbound(skuId, 1))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRODUCT_SKU_NOT_FOUND"));
        record(user, inbound(999_999_999L, 1)).andExpect(status().isNotFound());
        assertThat(txnCount(skuId)).isEqualTo(2);
    }

    @Test
    @DisplayName("동시 입고·감소 (시나리오 5): 입고 10건(+3)·감소 10건(−7)이 한꺼번에 와도 최종 = 100+30−70, 이력 순서대로 변동 후 수량이 이어진다 (잠금으로 한 줄 처리)")
    void concurrentInboundAndDecrease() throws Exception {
        long skuId = createProduct(1).get(0);
        commandService.record(adminId, true, new InventoryTransactionRequest(skuId, InventoryTxnType.INBOUND, 100, null, null, null));

        List<Callable<Object>> jobs = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            jobs.add(job(new InventoryTransactionRequest(skuId, InventoryTxnType.INBOUND, 3, null, null, null)));
            jobs.add(job(new InventoryTransactionRequest(skuId, InventoryTxnType.ADJUST_OUT, 7, InventoryReasonCode.ETC, null, null)));
        }
        List<Object> results = runTogether(jobs);

        assertThat(results).allMatch(r -> !(r instanceof Throwable));
        assertThat(quantity(skuId)).isEqualTo(60);
        assertRunningTotalMatches(skuId, 21);
    }

    @Test
    @DisplayName("동시 감소가 재고보다 많을 때: 재고 5 에 1개씩 감소 10건 → 정확히 5건 성공·5건 409 INSUFFICIENT_STOCK, 최종 0 (음수 없음)")
    void concurrentDecreaseNeverNegative() throws Exception {
        long skuId = createProduct(1).get(0);
        commandService.record(adminId, true, new InventoryTransactionRequest(skuId, InventoryTxnType.INBOUND, 5, null, null, null));

        List<Callable<Object>> jobs = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            jobs.add(job(new InventoryTransactionRequest(skuId, InventoryTxnType.ADJUST_OUT, 1, InventoryReasonCode.LOST, null, null)));
        }
        List<Object> results = runTogether(jobs);

        assertThat(results).filteredOn(r -> !(r instanceof Throwable)).hasSize(5);
        assertThat(results).filteredOn(r -> r instanceof BusinessException be && be.getErrorCode() == ErrorCode.INSUFFICIENT_STOCK).hasSize(5);
        assertThat(quantity(skuId)).isZero();
        assertRunningTotalMatches(skuId, 6);
    }

    @Test
    @DisplayName("이력 조회(T05-03): 등록 응답의 Location 으로 한 건 200 → 옵션 이력 최신순(부호·처리자 이름) → 기간(오늘 포함/어제까지 0건) → 옵션 삭제 후에도 이력 남음(skuDeleted) / 1년 초과 400")
    void history() throws Exception {
        long skuId = createProduct(1).get(0);
        String location = record(user, inbound(skuId, 7)).andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        record(admin, "{\"skuId\":%d,\"txnType\":\"ADJUST_OUT\",\"quantity\":7,\"reasonCode\":\"SAMPLE\"}".formatted(skuId))
                .andExpect(status().isCreated());

        mockMvc.perform(get(location).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skuId").value(skuId))
                .andExpect(jsonPath("$.txnType").value("INBOUND"))
                .andExpect(jsonPath("$.signedQuantity").value(7))
                .andExpect(jsonPath("$.createdByName").value("입고테스트"));

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        mockMvc.perform(get(URL).param("skuId", String.valueOf(skuId)).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].txnType").value("ADJUST_OUT"))
                .andExpect(jsonPath("$.content[0].signedQuantity").value(-7))
                .andExpect(jsonPath("$.content[0].quantityAfter").value(0))
                .andExpect(jsonPath("$.content[0].reasonCode").value("SAMPLE"))
                .andExpect(jsonPath("$.content[1].txnType").value("INBOUND"));
        mockMvc.perform(get(URL).param("skuId", String.valueOf(skuId)).param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString()).cookie(user))
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get(URL).param("skuId", String.valueOf(skuId)).param("to", today.minusDays(1).toString()).cookie(user))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get(URL).param("from", "2025-01-01").param("to", "2026-01-02").cookie(user))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("to"));

        mockMvc.perform(delete("/api/v1/products/" + productIdOf(skuId)).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(URL).param("skuId", String.valueOf(skuId)).cookie(user))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].skuDeleted").value(true));
    }

    // ===== 도우미 =====

    /** 이력을 등록 순서(txn_id)로 따라가며 누적 수량 = 각 이력의 변동 후 수량, 마지막 = 현재고 */
    private void assertRunningTotalMatches(long skuId, int expectedRows) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT txn_type, quantity, quantity_after FROM inventory_transaction WHERE sku_id = ? ORDER BY txn_id", skuId);
        assertThat(rows).hasSize(expectedRows);
        int running = 0;
        for (Map<String, Object> row : rows) {
            int q = (Integer) row.get("quantity");
            running += InventoryTxnType.valueOf((String) row.get("txn_type")).increases() ? q : -q;
            assertThat(row.get("quantity_after")).isEqualTo(running);
        }
        assertThat(running).isEqualTo(quantity(skuId));
    }

    /** 관리자로 서비스 직접 호출 (컨트롤러 검증은 다른 테스트에서) — 결과 또는 예외를 돌려준다 */
    private Callable<Object> job(InventoryTransactionRequest request) {
        return () -> {
            try {
                return commandService.record(adminId, true, request);
            } catch (RuntimeException e) {
                return e;
            }
        };
    }

    /** 모든 작업을 출발선에서 동시에 시작 */
    private static List<Object> runTogether(List<Callable<Object>> jobs) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(jobs.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> job : jobs) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return job.call();
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private ResultActions record(Cookie[] who, String body) throws Exception {
        return mockMvc.perform(post(URL).with(csrf()).cookie(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String inbound(long skuId, int quantity) {
        return "{\"skuId\":%d,\"txnType\":\"INBOUND\",\"quantity\":%d}".formatted(skuId, quantity);
    }

    private int quantity(long skuId) {
        return jdbc.queryForObject("SELECT quantity FROM inventory WHERE sku_id = ?", Integer.class, skuId);
    }

    private int txnCount(long skuId) {
        return jdbc.queryForObject("SELECT count(*) FROM inventory_transaction WHERE sku_id = ?", Integer.class, skuId);
    }

    private long productIdOf(long skuId) {
        return jdbc.queryForObject("SELECT product_id FROM product_sku WHERE sku_id = ?", Long.class, skuId);
    }

    /** 전용 카테고리에 옵션 n개짜리 상품을 API 로 등록 → 옵션 ID 들 (옵션 순서대로) */
    private List<Long> createProduct(int skuCount) throws Exception {
        StringBuilder skus = new StringBuilder();
        for (int i = 0; i < skuCount; i++) {
            skus.append(i == 0 ? "" : ",").append("{\"optionName\":\"옵션").append(i + 1).append("\",\"salePrice\":9000}");
        }
        MvcResult created = mockMvc.perform(post("/api/v1/products").with(csrf()).cookie(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":%d,\"productName\":\"입고상품\",\"unit\":\"EA\",\"skus\":[%s]}".formatted(categoryId, skus)))
                .andExpect(status().isCreated()).andReturn();
        long productId = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.productId")).longValue();
        return jdbc.queryForList("SELECT sku_id FROM product_sku WHERE product_id = ? ORDER BY sort_order, sku_id", Long.class, productId);
    }

    /** 영문 대문자 5자 무작위 카테고리 코드 (공유 DB 에서 다른 테스트와 겹치지 않게) */
    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }

    private long createUser(UserRole role) {
        String loginId = "it" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "입고테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return param.getUserId();
    }

    private ResultActions login(long id) throws Exception {
        String loginId = jdbc.queryForObject("SELECT login_id FROM app_user WHERE user_id = ?", String.class, id);
        String ip = "it-" + UUID.randomUUID();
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
