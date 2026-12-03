package com.hairlounge.mirae.domain.product;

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
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 상품 통합 테스트 — 실제 로그인한 관리자의 등록(자동 채번)과 일반 사용자의 조회. (T03-02, docs/menus/M03-product.md 시나리오 1~7·10)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 이 테스트는 데이터를 커밋하므로 테스트마다 <b>전용 카테고리</b>를 만들어
 * 그 안에서만 등록·조회하고(채번 결과를 정확히 확인), 끝나면 옵션·상품·카테고리와 Redis 키를 지운다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class ProductIntegrationTest {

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
                + "VALUES (?, ?, 0) RETURNING category_id", Long.class, categoryCode, "통합" + UUID.randomUUID());
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM product_sku WHERE product_id IN (SELECT product_id FROM product WHERE category_id = ?)", categoryId);
        jdbc.update("DELETE FROM product WHERE category_id = ?", categoryId);
        jdbc.update("DELETE FROM product_category WHERE category_id = ?", categoryId);
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("관리자 등록: 옵션 3개 → {카테고리}-0001 + -01~-03, 옵션 없는 상품 → -0002 + 옵션 코드 = 상품코드, 201 + Location (시나리오 1·4)")
    void createWithAutoCodes() throws Exception {
        String code = categoryCode + "-0001";
        MvcResult first = createProduct("""
                {"categoryId":%d,"productName":"OO 염모제","brand":"OO","spec":"80g","unit":"EA","skus":[
                  {"optionName":"6N","purchasePrice":6000,"salePrice":9000,"safetyStock":5},
                  {"optionName":"7N","purchasePrice":6000,"salePrice":9000,"safetyStock":10},
                  {"optionName":"8N","salePrice":9500}]}""".formatted(categoryId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productCode").value(code))
                .andExpect(jsonPath("$.skus[*].skuCode", contains(code + "-01", code + "-02", code + "-03")))
                .andExpect(jsonPath("$.skus[*].optionName", contains("6N", "7N", "8N")))
                .andExpect(jsonPath("$.skus[2].purchasePrice").value(0))
                .andExpect(jsonPath("$.skus[2].safetyStock").value(0))
                .andReturn();
        long id = ((Number) JsonPath.read(first.getResponse().getContentAsString(), "$.productId")).longValue();
        assertThat(first.getResponse().getHeader("Location")).isEqualTo("/api/v1/products/" + id);

        createProduct("""
                {"categoryId":%d,"productName":"커트 가위","unit":"EA","skus":[{"salePrice":89000}]}""".formatted(categoryId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productCode").value(categoryCode + "-0002"))
                .andExpect(jsonPath("$.skus", hasSize(1)))
                .andExpect(jsonPath("$.skus[0].skuCode").value(categoryCode + "-0002"))
                .andExpect(jsonPath("$.skus[0].optionName").doesNotExist());
    }

    @Test
    @DisplayName("일반 사용자 조회: 매입가 없음(시나리오 6), 키워드 7n 으로 옵션명 일치 상품만(시나리오 7), 관리자 상세에는 매입가")
    void userReadsWithoutPurchasePrice() throws Exception {
        createProduct(dye("OO 염모제")).andExpect(status().isCreated());
        MvcResult scissors = createProduct("""
                {"categoryId":%d,"productName":"커트 가위","unit":"EA","skus":[{"purchasePrice":50000,"salePrice":89000}]}"""
                .formatted(categoryId)).andExpect(status().isCreated()).andReturn();
        long scissorsId = ((Number) JsonPath.read(scissors.getResponse().getContentAsString(), "$.productId")).longValue();

        mockMvc.perform(get("/api/v1/products").param("categoryId", String.valueOf(categoryId)).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].productName", contains("OO 염모제", "커트 가위")))
                .andExpect(jsonPath("$.content[0].skus[0].salePrice").value(9000))
                .andExpect(jsonPath("$.content[0].skus[0].purchasePrice").doesNotExist());
        mockMvc.perform(get("/api/v1/products").param("categoryId", String.valueOf(categoryId)).param("keyword", "7n").cookie(user))
                .andExpect(jsonPath("$.content[*].productName", contains("OO 염모제")));
        mockMvc.perform(get("/api/v1/products/" + scissorsId).cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus[0].purchasePrice").value(50000));
    }

    @Test
    @DisplayName("거부: 옵션명 7N/7n 409(시나리오 10), 이미 쓰인 상품코드 409(시나리오 3), 사용 안 함 카테고리 400, 일반 사용자 등록 403(시나리오 2)")
    void rejections() throws Exception {
        createProduct("""
                {"categoryId":%d,"productName":"A","unit":"EA","skus":[{"optionName":"7N","salePrice":1},{"optionName":"7n","salePrice":1}]}"""
                .formatted(categoryId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_OPTION_DUPLICATED"));

        createProduct(dye("원본")).andExpect(status().isCreated());
        createProduct("""
                {"productCode":"%s-0001","categoryId":%d,"productName":"복제","unit":"EA","skus":[{"salePrice":1}]}"""
                .formatted(categoryCode, categoryId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_CODE_DUPLICATED"));

        jdbc.update("UPDATE product_category SET is_active = FALSE WHERE category_id = ?", categoryId);
        createProduct(dye("숨긴 카테고리"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("categoryId"));

        mockMvc.perform(post("/api/v1/products").with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON).content(dye("권한없음")))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM product WHERE category_id = ?", Long.class, categoryId)).isEqualTo(1);
    }

    // ===== 도우미 =====

    private String dye(String name) {
        return """
                {"categoryId":%d,"productName":"%s","unit":"EA","skus":[
                  {"optionName":"6N","purchasePrice":6000,"salePrice":9000},{"optionName":"7N","purchasePrice":6000,"salePrice":9000}]}"""
                .formatted(categoryId, name);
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
        String loginId = "pi" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "상품테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId) throws Exception {
        String ip = "pi-" + UUID.randomUUID();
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
