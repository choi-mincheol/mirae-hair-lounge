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
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 상품 카테고리 통합 테스트 — 실제 로그인한 관리자가 등록·수정·삭제하고, 일반 사용자는 조회만 되는지.
 * (T03-01, docs/menus/M03-product.md 시나리오 C1~C4)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). DB 는 다른 테스트와 공유되고 이 테스트는 데이터를 커밋하므로,
 * 무작위 코드·이름을 쓰고 끝나면 만든 상품·카테고리를 지운다. Redis 키도 모두 지운다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class ProductCategoryIntegrationTest {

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
    private final List<Long> categoryIds = new ArrayList<>();
    private final List<Long> productIds = new ArrayList<>();
    private Cookie[] admin;
    private Cookie[] user;

    @BeforeEach
    void login() throws Exception {
        admin = cookies(login(createUser(UserRole.ADMIN)));
        user = cookies(login(createUser(UserRole.USER)));
    }

    @AfterEach
    void cleanUp() {
        productIds.forEach(id -> jdbc.update("DELETE FROM product WHERE product_id = ?", id));
        categoryIds.forEach(id -> jdbc.update("DELETE FROM product_category WHERE category_id = ?", id));
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("관리자: 등록(201) → 목록에 보임 → 사용 안 함으로 수정하면 active=true 목록에서 빠짐 → 상품 연결 시 삭제 409 → 상품 없으면 삭제 204 → 404 / 감사 로그 등록·수정·삭제 세 줄 (T08-01b)")
    void adminLifecycle() throws Exception {
        String code = randomCategoryCode();
        String name = "통합" + UUID.randomUUID().toString().substring(0, 8);

        MvcResult created = mockMvc.perform(post("/api/v1/product-categories").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryCode\":\"" + code + "\",\"categoryName\":\"  " + name + " \",\"sortOrder\":55}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryName").value(name))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        long id = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.categoryId")).longValue();
        categoryIds.add(id);
        assertThat(created.getResponse().getHeader("Location")).isEqualTo("/api/v1/product-categories/" + id);

        mockMvc.perform(get("/api/v1/product-categories").param("active", "true").cookie(user))
                .andExpect(jsonPath("$[*].categoryCode", hasItem(code)));

        mockMvc.perform(put("/api/v1/product-categories/" + id).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryCode\":\"ZZZZZ\",\"categoryName\":\"" + name + "-수정\",\"sortOrder\":56,\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryCode").value(code)) // 코드는 바뀌지 않는다
                .andExpect(jsonPath("$.categoryName").value(name + "-수정"))
                .andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get("/api/v1/product-categories").param("active", "true").cookie(user))
                .andExpect(jsonPath("$[*].categoryCode", not(hasItem(code))));
        mockMvc.perform(get("/api/v1/product-categories").cookie(user))
                .andExpect(jsonPath("$[*].categoryCode", hasItem(code)));

        long productId = insertProduct(id);
        mockMvc.perform(delete("/api/v1/product-categories/" + id).with(csrf()).cookie(admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"));

        jdbc.update("DELETE FROM product WHERE product_id = ?", productId);
        mockMvc.perform(delete("/api/v1/product-categories/" + id).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/product-categories/" + id).cookie(user))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));


        // 감사 로그 (T08-01b): 등록·수정·삭제 세 줄 — 사용 중 409 는 기록 없음, 수정은 바뀐 항목(이름·정렬·사용 여부) 전·후,
        // 삭제 후에도 코드로 알아볼 수 있다
        assertThat(jdbc.queryForList("SELECT action FROM audit_log WHERE target_type = 'PRODUCT_CATEGORY' AND target_id = ? "
                + "ORDER BY audit_id", String.class, id)).containsExactly("CREATE", "UPDATE", "DELETE");
        assertThat(jdbc.queryForObject("SELECT detail #>> '{changes,active,after}' || ',' || (detail #>> '{changes,sortOrder,after}') "
                + "FROM audit_log WHERE target_type = 'PRODUCT_CATEGORY' AND target_id = ? AND action = 'UPDATE'", String.class, id))
                .isEqualTo("false,56");
        assertThat(jdbc.queryForObject("SELECT detail #>> '{target,categoryCode}' FROM audit_log "
                + "WHERE target_type = 'PRODUCT_CATEGORY' AND target_id = ? AND action = 'DELETE'", String.class, id)).isEqualTo(code);
    }

    @Test
    @DisplayName("코드·이름 중복 409 — 기본 카테고리(PRM 파마약)와 겹치면 거부된다")
    void duplicates() throws Exception {
        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryCode\":\"PRM\",\"categoryName\":\"새이름" + UUID.randomUUID() + "\",\"sortOrder\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_CODE_DUPLICATED"));
        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryCode\":\"" + randomCategoryCode()
                                + "\",\"categoryName\":\"파마약\",\"sortOrder\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NAME_DUPLICATED"));
    }

    @Test
    @DisplayName("일반 사용자: 조회는 되고(기본 카테고리 포함) 등록·수정·삭제는 403")
    void userReadOnly() throws Exception {
        mockMvc.perform(get("/api/v1/product-categories").cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].categoryCode", hasItem("PRM")));
        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryCode\":\"ABCDE\",\"categoryName\":\"x\",\"sortOrder\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/product-categories/1").with(csrf()).cookie(user))
                .andExpect(status().isForbidden());
    }

    // ===== 도우미 =====

    /** 영문 대문자 5자 무작위 카테고리 코드 (공유 DB 에서 다른 테스트와 겹치지 않게) */
    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }

    private long insertProduct(long categoryId) {
        long id = jdbc.queryForObject(
                "INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '통합상품') RETURNING product_id",
                Long.class, "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase(), categoryId);
        productIds.add(id);
        return id;
    }

    private String createUser(UserRole role) {
        String loginId = "pc" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "카테고리테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId) throws Exception {
        String ip = "pc-" + UUID.randomUUID();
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
