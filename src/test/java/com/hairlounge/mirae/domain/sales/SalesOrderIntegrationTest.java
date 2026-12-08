package com.hairlounge.mirae.domain.sales;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 판매 통합 테스트 — T06-01 등록 (시나리오: docs/menus/M05-sales.md 5장 1·2·3), T06-02 상세·목록·수정·삭제·확정 건 잠금(시나리오 7)·
 * 동시 확정 중 삭제 대기·판매 이력 있는 거래처 삭제 409, T06-03 확정·취소 재고 연동(시나리오 4·5·6·8·9)·취소 권한·확정 시 재검사.
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 테스트마다 전용 거래처·카테고리·상품을 DB 에 직접 만들고,
 * 끝나면 그 거래처의 판매(품목은 함께 삭제)·옵션·상품·카테고리·거래처와 Redis 키를 지운다.
 * 판매일은 오늘(한국 날짜)이라 doc_sequence 의 오늘 번호는 남는다 (다른 테스트와 함께 써도 번호가 겹치지 않는 것이 확인 대상).
 * 확정·취소로 재고 이력이 생긴 옵션은 지울 수 없다(재고 이력은 앱 계정이 지울 수 없음 V5 + FK) — 그 옵션·상품·카테고리는
 * 전용 코드로 격리된 채 남기고, 이력이 없는 것만 지운다 (재고 이력 통합 테스트와 같은 방식).</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class SalesOrderIntegrationTest {

    private static final String PASSWORD = "Mirae#2026Erp";
    private static final String URL = "/api/v1/sales-orders";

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
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<String> redisKeys = new ArrayList<>();
    private Cookie[] user;
    private long userId;
    private long customerId;
    private long categoryId;
    private long productId;
    private long dyeSku;      // 9,000원
    private long scissorsSku; // 89,000원

    @BeforeEach
    void setUp() throws Exception {
        String loginId = createUser(UserRole.USER);
        userId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE login_id = ?", Long.class, loginId);
        user = cookies(login(loginId));
        customerId = jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, '헤어살롱 봄') RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)));
        categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, randomCategoryCode(), "판매통합" + UUID.randomUUID());
        String code = "SI" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        productId = jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name, spec, unit) "
                + "VALUES (?, ?, 'OO 염모제', '100ml', 'BOTTLE') RETURNING product_id", Long.class, code, categoryId);
        dyeSku = newSku(code + "-01", "6N", 9000);
        scissorsSku = newSku(code + "-02", "7N", 89000);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM sales_order WHERE customer_id = ?", customerId);
        // 재고 이력이 없는 옵션만 재고 행·옵션을 지운다 (이력 있는 옵션은 남김 — 클래스 주석)
        String noHistory = " AND NOT EXISTS (SELECT 1 FROM inventory_transaction t WHERE t.sku_id = %s)";
        jdbc.update("DELETE FROM inventory WHERE sku_id IN (SELECT sku_id FROM product_sku WHERE product_id = ?)"
                + noHistory.formatted("inventory.sku_id"), productId);
        jdbc.update("DELETE FROM product_sku WHERE product_id = ?" + noHistory.formatted("product_sku.sku_id"), productId);
        jdbc.update("DELETE FROM product WHERE product_id = ? AND NOT EXISTS (SELECT 1 FROM product_sku s WHERE s.product_id = ?)",
                productId, productId);
        jdbc.update("DELETE FROM product_category WHERE category_id = ? AND NOT EXISTS (SELECT 1 FROM product p WHERE p.category_id = ?)",
                categoryId, categoryId);
        jdbc.update("DELETE FROM customer WHERE customer_id = ?", customerId);
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("일반 사용자 등록 → 201: 화면이 보낸 금액(조작)은 무시하고 서버 계산값 저장, 판매번호 SO-오늘-0000, 등록자·스냅샷 저장, 같은 옵션 줄 합산")
    void createIgnoresClientAmounts() throws Exception {
        String today = BusinessTime.today(clock).toString();
        // totalAmount·supplyAmount·amount 는 요청 형식에 없는 값 → 무시된다 (금액 조작 방지 — 시나리오 2)
        MvcResult result = create("""
                {"customerId":%d,"orderDate":"%s","memo":"오후 납품","totalAmount":1,"supplyAmount":1,
                 "items":[{"skuId":%d,"quantity":10,"amount":1},{"skuId":%d,"quantity":3,"unitPrice":85000},
                          {"skuId":%d,"quantity":2,"unitPrice":9000}]}""".formatted(customerId, today, dyeSku, scissorsSku, dyeSku))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.matchesPattern("/api/v1/sales-orders/\\d+")))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.totalAmount").value(363000))
                .andReturn();
        long orderId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.orderId")).longValue();
        String orderNo = JsonPath.read(result.getResponse().getContentAsString(), "$.orderNo");

        // 9,000 × (10 + 2) + 85,000 × 3 = 363,000 → 공급가액 330,000, 세액 33,000
        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", orderId);
        assertThat(order.get("order_no")).isEqualTo(orderNo);
        assertThat(orderNo).matches("SO-" + LocalDate.parse(today).format(DateTimeFormatter.BASIC_ISO_DATE) + "-\\d{4,}");
        assertThat(order.get("status")).isEqualTo("DRAFT");
        assertThat(order.get("total_amount").toString()).isEqualTo("363000");
        assertThat(order.get("supply_amount").toString()).isEqualTo("330000");
        assertThat(order.get("vat_amount").toString()).isEqualTo("33000");
        assertThat(order.get("created_by")).isEqualTo(userId);
        assertThat(order.get("memo")).isEqualTo("오후 납품");

        // 상품 정보를 바꿔도 저장된 품목(스냅샷)은 그대로
        jdbc.update("UPDATE product SET product_name = '이름 바뀜' WHERE product_id = ?", productId);
        assertThat(jdbc.queryForList("SELECT line_no, sku_id, product_name_snapshot, option_name_snapshot, spec_snapshot, unit_snapshot, "
                        + "quantity, base_price, unit_price, amount FROM sales_order_item WHERE order_id = ? ORDER BY line_no", orderId))
                .extracting(r -> r.get("line_no"), r -> r.get("sku_id"), r -> r.get("product_name_snapshot"), r -> r.get("option_name_snapshot"),
                        r -> r.get("spec_snapshot"), r -> r.get("unit_snapshot"), r -> r.get("quantity"),
                        r -> r.get("base_price").toString(), r -> r.get("unit_price").toString(), r -> r.get("amount").toString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, dyeSku, "OO 염모제", "6N", "100ml", "BOTTLE", 12, "9000", "9000", "108000"),
                        org.assertj.core.groups.Tuple.tuple(2, scissorsSku, "OO 염모제", "7N", "100ml", "BOTTLE", 3, "89000", "85000", "255000"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_transaction WHERE ref_type = 'SALES_ORDER' AND ref_id = ?",
                Integer.class, orderId)).as("임시 저장은 재고를 건드리지 않는다").isZero();
    }

    @Test
    @DisplayName("연속 등록하면 같은 판매일 안에서 번호가 1씩 늘어난다")
    void consecutiveNumbers() throws Exception {
        String body = "{\"customerId\":%d,\"orderDate\":\"2026-12-20\",\"items\":[{\"skuId\":%d,\"quantity\":1}]}".formatted(customerId, dyeSku);
        String first = JsonPath.read(create(body.replace("2026-12-20", BusinessTime.today(clock).toString()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.orderNo");
        String second = JsonPath.read(create(body.replace("2026-12-20", BusinessTime.today(clock).toString()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.orderNo");

        int a = Integer.parseInt(first.substring(first.lastIndexOf('-') + 1));
        int b = Integer.parseInt(second.substring(second.lastIndexOf('-') + 1));
        assertThat(b).isEqualTo(a + 1);
        assertThat(second.substring(0, second.lastIndexOf('-'))).isEqualTo(first.substring(0, first.lastIndexOf('-')));
    }

    @Test
    @DisplayName("비활성 거래처 409 / 판매중지 옵션 409 / 삭제된 옵션 404 / 판매일 범위 밖 400 — 어느 경우도 판매가 저장되지 않는다 (시나리오 3)")
    void rejectedOrdersAreNotSaved() throws Exception {
        String today = BusinessTime.today(clock).toString();
        String body = "{\"customerId\":%d,\"orderDate\":\"%s\",\"items\":[{\"skuId\":%d,\"quantity\":1}]}";

        jdbc.update("UPDATE customer SET status = 'INACTIVE' WHERE customer_id = ?", customerId);
        create(body.formatted(customerId, today, dyeSku))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_INACTIVE"));
        jdbc.update("UPDATE customer SET status = 'ACTIVE' WHERE customer_id = ?", customerId);

        jdbc.update("UPDATE product_sku SET status = 'STOPPED' WHERE sku_id = ?", dyeSku);
        create(body.formatted(customerId, today, dyeSku))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_STOPPED"))
                .andExpect(jsonPath("$.errors[0].field").value("items[0].skuId"));

        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", scissorsSku);
        create(body.formatted(customerId, today, scissorsSku))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_NOT_FOUND"));

        create(body.formatted(customerId, BusinessTime.today(clock).plusDays(31), dyeSku))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("orderDate"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_order WHERE customer_id = ?", Integer.class, customerId)).isZero();
    }

    @Test
    @DisplayName("비로그인 등록 401")
    void anonymous() throws Exception {
        mockMvc.perform(post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":1,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":1,\"quantity\":1}]}"))
                .andExpect(status().isUnauthorized());
    }

    // ===== 목록 · 상세 · 수정 · 삭제 (T06-02) =====

    @Test
    @DisplayName("등록 → Location 상세 200 → 목록(거래처 조건, 임시 저장 합계) → 수정 200(판매번호 유지·금액 재계산·품목 교체) → 삭제 204 → 상세 404")
    void draftLifecycle() throws Exception {
        LocalDate today = BusinessTime.today(clock);
        MvcResult created = create("{\"customerId\":%d,\"orderDate\":\"%s\",\"items\":[{\"skuId\":%d,\"quantity\":2}]}"
                .formatted(customerId, today, dyeSku)).andExpect(status().isCreated()).andReturn();
        String location = created.getResponse().getHeader("Location");
        String orderNo = JsonPath.read(created.getResponse().getContentAsString(), "$.orderNo");
        long orderId = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.orderId")).longValue();

        // 등록 응답의 Location 으로 상세 조회 — 등록자 이름·품목
        mockMvc.perform(get(location).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNo").value(orderNo))
                .andExpect(jsonPath("$.createdByName").value("판매테스트"))
                .andExpect(jsonPath("$.items[0].skuId").value(dyeSku))
                .andExpect(jsonPath("$.totalAmount").value(18000));
        // 거래처별 목록 — 한 건, 임시 저장 합계
        mockMvc.perform(get(URL).cookie(user).param("customerId", String.valueOf(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orderNo").value(orderNo))
                .andExpect(jsonPath("$.content[0].itemCount").value(1))
                .andExpect(jsonPath("$.confirmedTotal").value(0))
                .andExpect(jsonPath("$.draftTotal").value(18000));

        // 수정: 판매일을 어제로, 품목 교체(가위 1 + 염모제 1 단가 8,000) → 97,000원. 금액 조작 필드는 무시
        String newDate = today.minusDays(1).toString();
        mockMvc.perform(put(location).with(csrf()).cookie(user).contentType(MediaType.APPLICATION_JSON).content("""
                        {"customerId":%d,"orderDate":"%s","memo":"수정됨","totalAmount":1,
                         "items":[{"skuId":%d,"quantity":1},{"skuId":%d,"quantity":1,"unitPrice":8000}]}"""
                        .formatted(customerId, newDate, scissorsSku, dyeSku)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNo").value(orderNo))
                .andExpect(jsonPath("$.orderDate").value(newDate))
                .andExpect(jsonPath("$.totalAmount").value(97000))
                .andExpect(jsonPath("$.items.length()").value(2));
        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", orderId);
        assertThat(order.get("order_no")).as("판매일이 바뀌어도 번호는 그대로").isEqualTo(orderNo);
        assertThat(order.get("total_amount").toString()).isEqualTo("97000");
        assertThat(order.get("supply_amount").toString()).isEqualTo("88182");
        assertThat(order.get("vat_amount").toString()).isEqualTo("8818");
        assertThat(order.get("memo")).isEqualTo("수정됨");
        assertThat(order.get("updated_by")).isEqualTo(userId);
        assertThat(jdbc.queryForList("SELECT sku_id FROM sales_order_item WHERE order_id = ? ORDER BY line_no", Long.class, orderId))
                .containsExactly(scissorsSku, dyeSku);

        // 삭제 → 품목까지 사라지고 상세 404
        mockMvc.perform(delete(location).with(csrf()).cookie(user)).andExpect(status().isNoContent());
        mockMvc.perform(get(location).cookie(user))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_order_item WHERE order_id = ?", Integer.class, orderId)).isZero();

        // 감사 로그 (T08-01): 등록·수정·삭제 세 줄 — 행위자·아이디 스냅샷·IP, 판매가 지워져도 판매번호로 알아볼 수 있다
        assertThat(audits(orderId)).containsExactly("CREATE", "UPDATE", "DELETE");
        assertThat(jdbc.queryForList("SELECT user_id FROM audit_log WHERE target_type = 'SALES_ORDER' AND target_id = ?",
                Long.class, orderId)).containsOnly(userId);
        Map<String, Object> update = jdbc.queryForMap("SELECT login_id, client_ip, detail::text AS detail FROM audit_log "
                + "WHERE target_type = 'SALES_ORDER' AND target_id = ? AND action = 'UPDATE'", orderId);
        assertThat(update.get("login_id")).isNotNull();
        assertThat(update.get("client_ip")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT detail #>> '{target,orderNo}' FROM audit_log "
                + "WHERE target_type = 'SALES_ORDER' AND target_id = ? AND action = 'DELETE'", String.class, orderId)).isEqualTo(orderNo);
        assertThat(jdbc.queryForObject("SELECT detail -> 'changes' ->> 'memo' FROM audit_log "
                + "WHERE target_type = 'SALES_ORDER' AND target_id = ? AND action = 'UPDATE'", String.class, orderId))
                .as("메모는 값 없이 바뀌었다는 사실만").isEqualTo("{\"changed\": true}");
        assertThat((String) update.get("detail")).contains("\"orderDate\"", "\"totalAmount\"", "\"priceOverrides\"", "\"unitPrice\": 8000")
                .doesNotContain("수정됨");
    }

    @Test
    @DisplayName("확정·취소된 판매는 수정·삭제 409 INVALID_ORDER_STATUS — 저장 값은 그대로 (시나리오 7)")
    void confirmedOrderIsLocked() throws Exception {
        long orderId = createDraft();
        jdbc.update("UPDATE sales_order SET status = 'CONFIRMED', confirmed_at = now() WHERE order_id = ?", orderId);

        mockMvc.perform(put(URL + "/" + orderId).with(csrf()).cookie(user).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":%d,\"orderDate\":\"%s\",\"items\":[{\"skuId\":%d,\"quantity\":9}]}"
                                .formatted(customerId, BusinessTime.today(clock), scissorsSku)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"))
                .andExpect(jsonPath("$.detail").value("확정·취소된 판매는 수정할 수 없습니다."));
        mockMvc.perform(delete(URL + "/" + orderId).with(csrf()).cookie(user))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"));

        jdbc.update("UPDATE sales_order SET status = 'CANCELED', canceled_at = now(), cancel_reason = '테스트' WHERE order_id = ?", orderId);
        mockMvc.perform(delete(URL + "/" + orderId).with(csrf()).cookie(user)).andExpect(status().isConflict());

        Map<String, Object> after = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", orderId);
        assertThat(after.get("total_amount").toString()).isEqualTo("9000");
        assertThat(after.get("updated_by")).isEqualTo(userId);
        assertThat(jdbc.queryForList("SELECT quantity FROM sales_order_item WHERE order_id = ?", Integer.class, orderId)).containsExactly(1);
    }

    @Test
    @DisplayName("동시성: 다른 트랜잭션이 판매 행을 잠그고 확정하는 중에 삭제 요청 → 잠금이 풀릴 때까지 기다렸다가 바뀐 상태를 보고 409 (삭제되지 않음)")
    void deleteWaitsForConcurrentConfirm() throws Exception {
        long orderId = createDraft();
        CountDownLatch locked = new CountDownLatch(1);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        // 확정(T06-03)을 흉내 — 행을 잠그고 상태를 바꾼 뒤 잠시 뒤에 커밋
        Thread confirmer = new Thread(() -> tx.executeWithoutResult(status -> {
            jdbc.queryForObject("SELECT status FROM sales_order WHERE order_id = ? FOR UPDATE", String.class, orderId);
            jdbc.update("UPDATE sales_order SET status = 'CONFIRMED', confirmed_at = now() WHERE order_id = ?", orderId);
            locked.countDown();
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        confirmer.start();
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        long started = System.nanoTime();
        mockMvc.perform(delete(URL + "/" + orderId).with(csrf()).cookie(user))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"));
        long waitedMillis = (System.nanoTime() - started) / 1_000_000;
        confirmer.join(10_000);

        assertThat(waitedMillis).as("확정 트랜잭션이 커밋될 때까지 기다림").isGreaterThanOrEqualTo(300);
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order WHERE order_id = ?", String.class, orderId)).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("판매 이력이 있는 거래처는 관리자도 삭제 불가 409 CUSTOMER_HAS_ORDERS — 판매를 지우면 삭제 가능 (F-CUS-04)")
    void customerWithOrdersCannotBeDeleted() throws Exception {
        Cookie[] admin = cookies(login(createUser(UserRole.ADMIN)));
        long orderId = createDraft();

        mockMvc.perform(delete("/api/v1/customers/" + customerId).with(csrf()).cookie(admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_ORDERS"));
        assertThat(jdbc.queryForObject("SELECT is_deleted FROM customer WHERE customer_id = ?", Boolean.class, customerId)).isFalse();

        mockMvc.perform(delete(URL + "/" + orderId).with(csrf()).cookie(user)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/customers/" + customerId).with(csrf()).cookie(admin)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT is_deleted FROM customer WHERE customer_id = ?", Boolean.class, customerId)).isTrue();
    }

    @Test
    @DisplayName("비로그인 목록·상세·수정·삭제 401")
    void anonymousCrud() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + "/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(put(URL + "/1").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(URL + "/1").with(csrf())).andExpect(status().isUnauthorized());
    }

    // ===== 확정 · 취소 (T06-03) =====

    @Test
    @DisplayName("확정 → 재고 35→25 + 이력 SALE_OUT(판매 ID·판매번호) → 목록 확정 합계 → 취소 → 재고 25→35 + SALE_CANCEL_IN → 재취소·재확정 409 (시나리오 4·8·9)")
    void confirmAndCancelMoveStock() throws Exception {
        setStock(dyeSku, 35);
        long orderId = createDraft(dyeSku, 10);
        String orderNo = jdbc.queryForObject("SELECT order_no FROM sales_order WHERE order_id = ?", String.class, orderId);

        changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedByName").value("판매테스트"))
                .andExpect(jsonPath("$.confirmedAt").isNotEmpty());
        assertThat(stock(dyeSku)).isEqualTo(25);
        assertThat(saleTxns(orderId)).containsExactly("SALE_OUT 10 25 " + orderNo);
        mockMvc.perform(get(URL).cookie(user).param("customerId", String.valueOf(customerId)))
                .andExpect(jsonPath("$.confirmedTotal").value(90000))
                .andExpect(jsonPath("$.draftTotal").value(0));

        changeStatus(orderId, "{\"status\":\"CANCELED\",\"cancelReason\":\" 거래처 주문 취소 \"}", user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.cancelReason").value("거래처 주문 취소"))
                .andExpect(jsonPath("$.canceledByName").value("판매테스트"));
        assertThat(stock(dyeSku)).isEqualTo(35);
        assertThat(saleTxns(orderId)).containsExactly("SALE_OUT 10 25 " + orderNo, "SALE_CANCEL_IN 10 35 " + orderNo);

        changeStatus(orderId, "{\"status\":\"CANCELED\",\"cancelReason\":\"또 취소\"}", user)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("이미 취소된 판매입니다."));
        changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"));
        assertThat(stock(dyeSku)).isEqualTo(35);
        assertThat(saleTxns(orderId)).hasSize(2);
        // 감사 로그 (T08-01): 성공한 확정·취소만 (409 로 거절된 재취소·재확정은 기록 없음), 취소 사유 포함
        assertThat(audits(orderId)).containsExactly("CREATE", "CONFIRM", "CANCEL");
        assertThat(jdbc.queryForObject("SELECT detail ->> 'cancelReason' FROM audit_log "
                + "WHERE target_type = 'SALES_ORDER' AND target_id = ? AND action = 'CANCEL'", String.class, orderId)).isEqualTo("거래처 주문 취소");
    }

    @Test
    @DisplayName("재고 부족 확정 → 409 INSUFFICIENT_STOCK(부족한 줄 위치·요청·현재) — 다른 품목 재고도, 이력도, 판매 상태도 그대로 (시나리오 5)")
    void shortageChangesNothing() throws Exception {
        setStock(dyeSku, 35);
        setStock(scissorsSku, 1);
        long orderId = createDraft("{\"customerId\":%d,\"orderDate\":\"%s\",\"items\":[{\"skuId\":%d,\"quantity\":10},{\"skuId\":%d,\"quantity\":3}]}"
                .formatted(customerId, BusinessTime.today(clock), dyeSku, scissorsSku));

        changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("items[1].quantity"))
                .andExpect(jsonPath("$.errors[0].reason").value("재고 부족 — OO 염모제 7N: 요청 3개, 현재 1개"));

        assertThat(stock(dyeSku)).isEqualTo(35);
        assertThat(stock(scissorsSku)).isEqualTo(1);
        assertThat(saleTxns(orderId)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order WHERE order_id = ?", String.class, orderId)).isEqualTo("DRAFT");
        assertThat(audits(orderId)).as("실패한 확정은 감사 로그도 남지 않는다 (같은 트랜잭션 롤백)").containsExactly("CREATE");
    }

    @Test
    @DisplayName("동시성: 재고 5 에서 3개짜리 판매 두 건을 동시에 확정 → 한 건만 200, 다른 건 409 재고 부족, 재고 2·출고 이력 1건 (시나리오 6)")
    void concurrentConfirmsNeverOversell() throws Exception {
        setStock(dyeSku, 5);
        long first = createDraft(dyeSku, 3);
        long second = createDraft(dyeSku, 3);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (long orderId : List.of(first, second)) {
                results.add(pool.submit(() -> {
                    start.await();
                    return changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : results) {
                statuses.add(f.get(30, TimeUnit.SECONDS));
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(stock(dyeSku)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_transaction WHERE ref_type = 'SALES_ORDER' AND ref_id IN (?, ?)",
                Integer.class, first, second)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT status FROM sales_order WHERE order_id IN (?, ?) ORDER BY status", String.class, first, second))
                .containsExactly("CONFIRMED", "DRAFT");
    }

    @Test
    @DisplayName("취소 권한: 일반 사용자가 남이 등록한 판매 취소 → 403(재고 그대로) / 관리자는 취소 가능")
    void cancelPermission() throws Exception {
        setStock(dyeSku, 10);
        long orderId = createDraft(dyeSku, 4);
        changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user).andExpect(status().isOk());
        Cookie[] otherUser = cookies(login(createUser(UserRole.USER)));
        Cookie[] admin = cookies(login(createUser(UserRole.ADMIN)));
        String cancel = "{\"status\":\"CANCELED\",\"cancelReason\":\"반품\"}";

        changeStatus(orderId, cancel, otherUser)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        assertThat(stock(dyeSku)).isEqualTo(6);

        changeStatus(orderId, cancel, admin).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
        assertThat(stock(dyeSku)).isEqualTo(10);
    }

    @Test
    @DisplayName("확정 시 재검사: 그사이 판매중지된 옵션 409 PRODUCT_SKU_STOPPED, 비활성 거래처 409 — 재고 그대로, 판매는 임시 저장으로 남음")
    void confirmRechecksSkuAndCustomer() throws Exception {
        setStock(dyeSku, 10);
        long orderId = createDraft(dyeSku, 1);

        jdbc.update("UPDATE product_sku SET status = 'STOPPED' WHERE sku_id = ?", dyeSku);
        changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_STOPPED"))
                .andExpect(jsonPath("$.errors[0].field").value("items[0].skuId"));
        jdbc.update("UPDATE product_sku SET status = 'ON_SALE' WHERE sku_id = ?", dyeSku);

        jdbc.update("UPDATE customer SET status = 'INACTIVE' WHERE customer_id = ?", customerId);
        changeStatus(orderId, "{\"status\":\"CONFIRMED\"}", user)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_INACTIVE"));

        assertThat(stock(dyeSku)).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order WHERE order_id = ?", String.class, orderId)).isEqualTo("DRAFT");
    }

    // ===== 도우미 =====

    /** 오늘 날짜로 염모제 1개(9,000원) 임시 저장 → 판매 ID */
    private long createDraft() throws Exception {
        return createDraft(dyeSku, 1);
    }

    private ResultActions changeStatus(long orderId, String body, Cookie[] who) throws Exception {
        return mockMvc.perform(patch(URL + "/" + orderId).with(csrf()).cookie(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** 오늘 날짜로 옵션 하나·수량으로 임시 저장 → 판매 ID */
    private long createDraft(long skuId, int quantity) throws Exception {
        return createDraft("{\"customerId\":%d,\"orderDate\":\"%s\",\"items\":[{\"skuId\":%d,\"quantity\":%d}]}"
                .formatted(customerId, BusinessTime.today(clock), skuId, quantity));
    }

    private long createDraft(String body) throws Exception {
        MvcResult r = create(body).andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.orderId")).longValue();
    }

    /** 이 판매의 감사 로그 행위 (기록 순) — 감사 로그는 앱 계정이 지울 수 없어 남는다 (V7, 판매 ID 로 격리) */
    private List<String> audits(long orderId) {
        return jdbc.queryForList("SELECT action FROM audit_log WHERE target_type = 'SALES_ORDER' AND target_id = ? ORDER BY audit_id",
                String.class, orderId);
    }

    private void setStock(long skuId, int quantity) {
        jdbc.update("UPDATE inventory SET quantity = ? WHERE sku_id = ?", quantity, skuId);
    }

    private int stock(long skuId) {
        return jdbc.queryForObject("SELECT quantity FROM inventory WHERE sku_id = ?", Integer.class, skuId);
    }

    /** 이 판매로 생긴 재고 이력 — "유형 수량 변동후 메모" (등록 순) */
    private List<String> saleTxns(long orderId) {
        return jdbc.queryForList("SELECT txn_type || ' ' || quantity || ' ' || quantity_after || ' ' || memo FROM inventory_transaction "
                + "WHERE ref_type = 'SALES_ORDER' AND ref_id = ? ORDER BY txn_id", String.class, orderId);
    }



    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post(URL).with(csrf()).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** 옵션 + 재고 행(0개) — 앱에서 옵션을 만들 때처럼 (InventoryCommandService.openStock) */
    private long newSku(String skuCode, String optionName, int salePrice) {
        long skuId = jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, option_name, sale_price) VALUES (?, ?, ?, ?) RETURNING sku_id",
                Long.class, productId, skuCode, optionName, salePrice);
        jdbc.update("INSERT INTO inventory (sku_id, quantity) VALUES (?, 0)", skuId);
        return skuId;
    }

    /** 영문 대문자 5자 무작위 카테고리 코드 (공유 DB 에서 다른 테스트와 겹치지 않게) */
    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }

    private String createUser(UserRole role) {
        String loginId = "so" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "판매테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId) throws Exception {
        String ip = "so-" + UUID.randomUUID();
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
