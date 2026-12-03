package com.hairlounge.mirae.domain.inventory;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 재고 통합 테스트 — 상품 등록·옵션 추가 시 재고 행 자동 생성, 재고 현황 조회, 재고가 남은 상품·옵션 삭제 금지. (T05-01)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 테스트마다 <b>전용 카테고리</b>를 만들어 그 안에서만 등록·조회하고,
 * 끝나면 재고 행·옵션·상품·카테고리와 Redis 키를 지운다. 입고 API 는 T05-02 라서, 재고가 있는 상황은 DB 에 직접 수량을 넣어 만든다
 * (이력은 만들지 않는다 — 앱 계정은 이력을 지울 수 없다).</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class InventoryIntegrationTest {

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

    private final List<String> redisKeys = new ArrayList<>();
    private Cookie[] admin;
    private Cookie[] user;
    private long categoryId;
    private String categoryCode;

    @BeforeEach
    void setUp() throws Exception {
        admin = cookies(login(createUser(UserRole.ADMIN)));
        user = cookies(login(createUser(UserRole.USER)));
        categoryCode = randomCategoryCode();
        categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name, sort_order) "
                + "VALUES (?, ?, 0) RETURNING category_id", Long.class, categoryCode, "재고통합" + UUID.randomUUID());
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM inventory WHERE sku_id IN (SELECT s.sku_id FROM product_sku s JOIN product p ON p.product_id = s.product_id "
                + "WHERE p.category_id = ?)", categoryId);
        jdbc.update("DELETE FROM product_sku WHERE product_id IN (SELECT product_id FROM product WHERE category_id = ?)", categoryId);
        jdbc.update("DELETE FROM product WHERE category_id = ?", categoryId);
        jdbc.update("DELETE FROM product_category WHERE category_id = ?", categoryId);
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("상품 등록(옵션 2개) → 재고 현황에 옵션마다 0개로 나온다 (일반 사용자 조회) → 옵션 추가 → 행이 하나 늘어난다 → 옵션별 상세")
    void stockRowsFollowSkus() throws Exception {
        String code = categoryCode + "-0001";
        long productId = idOf(createProduct("""
                {"categoryId":%d,"productName":"OO 염모제","unit":"EA","skus":[
                  {"optionName":"6N","salePrice":9000,"safetyStock":5},{"optionName":"7N","salePrice":9000}]}""".formatted(categoryId))
                .andExpect(status().isCreated()).andReturn());

        listOfCategory(user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].skuCode", contains(code + "-01", code + "-02")))
                .andExpect(jsonPath("$.content[*].quantity", contains(0, 0)))
                .andExpect(jsonPath("$.content[*].belowSafety", contains(true, false)))   // 0 < 5 / 안전재고 0
                .andExpect(jsonPath("$.content[0].productName").value("OO 염모제"))
                .andExpect(jsonPath("$.content[0].lastInboundAt").doesNotExist());

        MvcResult added = mockMvc.perform(post("/api/v1/products/" + productId + "/skus").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"optionName\":\"8N\",\"salePrice\":9500}"))
                .andExpect(status().isCreated()).andReturn();
        long newSkuId = Long.parseLong(added.getResponse().getHeader("Location").replaceAll(".*/", ""));

        listOfCategory(user)
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[2].skuCode").value(code + "-03"));
        mockMvc.perform(get("/api/v1/inventories/" + newSkuId).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.optionName").value("8N"))
                .andExpect(jsonPath("$.quantity").value(0));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_transaction WHERE sku_id = ?", Integer.class, newSkuId))
                .as("재고 행 생성은 변동이 아니므로 이력이 없다").isZero();
    }

    @Test
    @DisplayName("안전재고 미달 필터: 미달 옵션만 / 판매중지 옵션도 현황에 나온다 / 삭제된 옵션은 빠지고 상세 404")
    void belowSafetyStoppedAndDeleted() throws Exception {
        long productId = idOf(createProduct("""
                {"categoryId":%d,"productName":"파마약","unit":"BOTTLE","skus":[
                  {"optionName":"약산성","salePrice":12000,"safetyStock":10},{"optionName":"알칼리","salePrice":12000,"safetyStock":3},
                  {"optionName":"단종","salePrice":12000}]}""".formatted(categoryId))
                .andExpect(status().isCreated()).andReturn());
        List<Long> skuIds = skuIds(productId);
        setQuantity(skuIds.get(0), 4);   // 4 < 10 미달
        setQuantity(skuIds.get(1), 3);   // 3 = 3 미달 아님
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/products/" + productId + "/skus/" + skuIds.get(1)).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"STOPPED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/products/" + productId + "/skus/" + skuIds.get(2)).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/inventories").param("categoryId", String.valueOf(categoryId)).param("belowSafety", "true").cookie(user))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].optionName").value("약산성"))
                .andExpect(jsonPath("$.content[0].quantity").value(4));
        listOfCategory(user)
                .andExpect(jsonPath("$.content[*].optionName", contains("약산성", "알칼리")))
                .andExpect(jsonPath("$.content[*].skuStatus", contains("ON_SALE", "STOPPED")))
                .andExpect(jsonPath("$.content[0].unit").value("BOTTLE"));
        mockMvc.perform(get("/api/v1/inventories/" + skuIds.get(2)).cookie(user))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_NOT_FOUND"));
    }

    @Test
    @DisplayName("재고가 남은 옵션·상품 삭제 → 409 PRODUCT_HAS_STOCK(문구에 옵션 코드·수량), 아무것도 삭제되지 않음 → 재고 0 으로 만든 뒤 삭제 204")
    void cannotDeleteWithStock() throws Exception {
        String code = categoryCode + "-0001";
        long productId = idOf(createProduct("""
                {"categoryId":%d,"productName":"커트 가위","unit":"EA","skus":[{"optionName":"6.0inch","salePrice":89000},
                  {"optionName":"6.5inch","salePrice":89000}]}""".formatted(categoryId))
                .andExpect(status().isCreated()).andReturn());
        List<Long> skuIds = skuIds(productId);
        setQuantity(skuIds.get(0), 2);

        mockMvc.perform(delete("/api/v1/products/" + productId + "/skus/" + skuIds.get(0)).with(csrf()).cookie(admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_HAS_STOCK"))
                .andExpect(jsonPath("$.detail", containsString(code + "-01 2개")));
        mockMvc.perform(delete("/api/v1/products/" + productId).with(csrf()).cookie(admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_HAS_STOCK"));
        listOfCategory(user).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/api/v1/products/" + productId).cookie(user)).andExpect(status().isOk());

        // 재고 없는 옵션은 지금도 삭제된다 → 재고를 0 으로 만들면 상품도 삭제된다
        mockMvc.perform(delete("/api/v1/products/" + productId + "/skus/" + skuIds.get(1)).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());
        setQuantity(skuIds.get(0), 0);
        mockMvc.perform(delete("/api/v1/products/" + productId).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());
        listOfCategory(user).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("비로그인 재고 현황 401, 허용하지 않은 정렬 400")
    void anonymousAndBadSort() throws Exception {
        mockMvc.perform(get("/api/v1/inventories")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/inventories").param("sort", "purchasePrice,desc").cookie(user))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    // ===== 도우미 =====

    private ResultActions listOfCategory(Cookie[] who) throws Exception {
        return mockMvc.perform(get("/api/v1/inventories").param("categoryId", String.valueOf(categoryId)).cookie(who));
    }

    /** 상품의 옵션 ID (표시 순서대로) */
    private List<Long> skuIds(long productId) {
        return jdbc.queryForList("SELECT sku_id FROM product_sku WHERE product_id = ? ORDER BY sort_order", Long.class, productId);
    }

    /** 입고 API(T05-02) 전이라 재고 수량을 DB 에 직접 넣는다 (이력 없음) */
    private void setQuantity(long skuId, int quantity) {
        jdbc.update("UPDATE inventory SET quantity = ? WHERE sku_id = ?", quantity, skuId);
    }

    private static long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.productId")).longValue();
    }

    private ResultActions createProduct(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/products").with(csrf()).cookie(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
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
        String loginId = "iv" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "재고테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId) throws Exception {
        String ip = "iv-" + UUID.randomUUID();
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
