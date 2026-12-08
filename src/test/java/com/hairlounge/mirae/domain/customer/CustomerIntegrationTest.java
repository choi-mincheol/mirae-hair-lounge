package com.hairlounge.mirae.domain.customer;

import java.util.Map;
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
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 거래처 통합 테스트 — 실제 로그인한 <b>일반 사용자</b>의 등록(자동 채번·번호 정리)·목록(마스킹)·상세·원문 조회·사업자번호 중복(T04-01),
 * 수정(일반 사용자)·비활성·삭제(관리자만, T04-02). (docs/menus/M04-customer.md 시나리오 1·2·3·5)
 *
 * <p>실제 앱 + embedded PostgreSQL + 로컬 Redis(15번 DB). 이 테스트는 데이터를 커밋하므로 테스트마다 <b>고유 지역명</b>으로 등록해
 * 그 지역으로만 조회하고, 끝나면 그 지역의 거래처와 Redis 키를 지운다.</p>
 */
@SpringBootTest(properties = {"spring.data.redis.database=15", "mirae.auth.rate-limit-delay=0s"})
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class CustomerIntegrationTest {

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
    private Cookie[] user;
    private Cookie[] admin;
    private String region;

    @BeforeEach
    void setUp() throws Exception {
        user = cookies(login(createUser(UserRole.USER)));
        admin = cookies(login(createUser(UserRole.ADMIN)));
        region = "통합" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM customer WHERE region = ?", region);
        redis.delete(redisKeys);
    }

    @Test
    @DisplayName("일반 사용자 등록 → 201 + C-숫자 코드, 번호는 숫자만 저장 / 목록은 대표자·휴대폰 마스킹 / 상세는 휴대폰만 마스킹 / unmask 원문 (시나리오 1·3)")
    void createListDetail() throws Exception {
        String businessNo = randomBusinessNo();
        MvcResult created = create("""
                {"salonName":"헤어살롱 봄","ownerName":"김민희","ownerPhone":"010-1234-5678","salonTel":"031-123-4567",
                 "businessNo":"%s","region":"%s","memo":"오전 배송"}""".formatted(dashed(businessNo), region))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerCode", matchesPattern("^C-[0-9]{4,8}$")))
                .andExpect(jsonPath("$.ownerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.ownerPhoneMasked").value(true))
                .andReturn();
        long id = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.customerId")).longValue();
        assertThat(created.getResponse().getHeader("Location")).isEqualTo("/api/v1/customers/" + id);
        assertThat(jdbc.queryForMap("SELECT owner_phone, salon_tel, business_no FROM customer WHERE customer_id = ?", id))
                .containsEntry("owner_phone", "01012345678")
                .containsEntry("salon_tel", "0311234567")
                .containsEntry("business_no", businessNo);

        mockMvc.perform(get("/api/v1/customers").param("region", region).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].ownerName").value("김*희"))
                .andExpect(jsonPath("$.content[0].ownerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.content[0].salonTel").value("031-123-4567"))
                .andExpect(content().string(not(containsString("1234-5678"))))
                .andExpect(content().string(not(containsString("김민희"))));

        mockMvc.perform(get("/api/v1/customers/" + id).cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerName").value("김민희"))
                .andExpect(jsonPath("$.ownerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.businessNo").value(dashed(businessNo)))
                .andExpect(jsonPath("$.memo").value("오전 배송"));

        mockMvc.perform(get("/api/v1/customers/" + id).param("unmask", "true").cookie(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerPhone").value("010-1234-5678"))
                .andExpect(jsonPath("$.ownerPhoneMasked").value(false));

        // 감사 로그: 등록 CREATE(T08-01b) + 원문 조회 한 번만 VIEW_PERSONAL_INFO(T08-01, 마스킹 조회는 기록 없음) — 두 줄 모두
        // 번호·대표자명 원문은 남기지 않는다. 원문 조회는 읽기 전용 트랜잭션이라 별도 트랜잭션으로 커밋된 기록이다
        // (T08-01b 에서 기대값 변경: 1줄 → 등록 포함 2줄, 순서까지 확인)
        List<Map<String, Object>> audits = jdbc.queryForList("SELECT action, detail::text AS detail FROM audit_log "
                + "WHERE target_type = 'CUSTOMER' AND target_id = ? ORDER BY audit_id", id);
        assertThat(audits).extracting(row -> row.get("action")).containsExactly("CREATE", "VIEW_PERSONAL_INFO");
        assertThat((String) audits.get(1).get("detail")).contains("ownerPhone");
        assertThat(audits).allSatisfy(row -> assertThat((String) row.get("detail")).doesNotContain("5678").doesNotContain("김민희"));
    }

    @Test
    @DisplayName("코드는 등록 순으로 1씩 커지고, 검색어(상호·대표자)·상태로 찾는다")
    void sequentialCodesAndSearch() throws Exception {
        String first = code(create(minimal("봄 미용실", "김민희")).andExpect(status().isCreated()).andReturn());
        String second = code(create(minimal("여름 헤어", "박서준")).andExpect(status().isCreated()).andReturn());

        assertThat(Long.parseLong(second.substring(2))).isEqualTo(Long.parseLong(first.substring(2)) + 1);
        mockMvc.perform(get("/api/v1/customers").param("region", region).cookie(user))
                .andExpect(jsonPath("$.content[*].customerCode", contains(first, second)));
        mockMvc.perform(get("/api/v1/customers").param("region", region).param("keyword", "서준").cookie(user))
                .andExpect(jsonPath("$.content[*].customerCode", contains(second)));
        mockMvc.perform(get("/api/v1/customers").param("region", region).param("status", "INACTIVE").cookie(user))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("같은 사업자번호(하이픈 유무 무관)로 다시 등록 → 409 BUSINESS_NO_DUPLICATED, 형식 오류 → 400 (시나리오 2)")
    void duplicateAndInvalidBusinessNo() throws Exception {
        String businessNo = randomBusinessNo();
        create("""
                {"salonName":"첫 미용실","businessNo":"%s","region":"%s"}""".formatted(businessNo, region))
                .andExpect(status().isCreated());

        create("""
                {"salonName":"둘째 미용실","businessNo":"%s","region":"%s"}""".formatted(dashed(businessNo), region))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUSINESS_NO_DUPLICATED"));
        create("""
                {"salonName":"형식 오류","businessNo":"123-45-678","region":"%s"}""".formatted(region))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("businessNo"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer WHERE region = ?", Long.class, region)).isEqualTo(1);
    }

    @Test
    @DisplayName("없는 거래처 상세 → 404 CUSTOMER_NOT_FOUND, 비로그인 목록 → 401")
    void notFoundAndUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/customers/" + Long.MAX_VALUE).cookie(user))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/customers")).andExpect(status().isUnauthorized());
    }

    // ===== 수정 · 상태 변경 · 삭제 (T04-02) =====

    @Test
    @DisplayName("일반 사용자 수정 → 200, 전체 수정(보내지 않은 휴대폰은 지워짐)·번호 숫자만 / 다른 거래처의 사업자번호로 수정 → 409, 내 번호 그대로는 통과 / 감사 로그 휴대폰 마스킹 (T08-01b)")
    void userUpdates() throws Exception {
        String mine = randomBusinessNo();
        String other = randomBusinessNo();
        long id = id(create("""
                {"salonName":"봄","ownerName":"김민희","ownerPhone":"01012345678","businessNo":"%s","region":"%s"}"""
                .formatted(mine, region)).andExpect(status().isCreated()).andReturn());
        create("""
                {"salonName":"다른 곳","businessNo":"%s","region":"%s"}""".formatted(other, region)).andExpect(status().isCreated());

        update(id, """
                {"salonName":" 봄 헤어 ","ownerName":"김민희","salonTel":"02-123-4567","businessNo":"%s","region":"%s"}"""
                .formatted(dashed(mine), region))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salonName").value("봄 헤어"))
                .andExpect(jsonPath("$.ownerPhone").doesNotExist())
                .andExpect(jsonPath("$.ownerPhoneMasked").value(false))
                .andExpect(jsonPath("$.salonTel").value("02-123-4567"));
        assertThat(jdbc.queryForMap("SELECT owner_phone, salon_tel, status FROM customer WHERE customer_id = ?", id))
                .containsEntry("owner_phone", null)
                .containsEntry("salon_tel", "021234567")
                .containsEntry("status", "ACTIVE");

        update(id, """
                {"salonName":"봄","businessNo":"%s","region":"%s"}""".formatted(other, region))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUSINESS_NO_DUPLICATED"));

        // 감사 로그 (T08-01b): 등록·수정 두 줄 (409 는 롤백 — 없음), 휴대폰은 마스킹된 값만 — 원문 번호는 어디에도 없음
        assertThat(audits(id)).containsExactly("CREATE", "UPDATE");
        String detail = jdbc.queryForObject("SELECT detail::text FROM audit_log WHERE target_type = 'CUSTOMER' AND target_id = ? "
                + "AND action = 'UPDATE'", String.class, id);
        assertThat(detail).contains("010-****-5678").contains("02-123-4567").doesNotContain("01012345678").doesNotContain("1234-5678")
                .doesNotContain("김민희");
        assertThat(jdbc.queryForObject("SELECT detail #>> '{changes,salonName,after}' FROM audit_log WHERE target_type = 'CUSTOMER' "
                + "AND target_id = ? AND action = 'UPDATE'", String.class, id)).isEqualTo("봄 헤어");
    }

    @Test
    @DisplayName("일반 사용자 비활성·삭제 → 403 (시나리오 5) / 관리자 비활성 → 상태 필터에 반영 → 삭제 204 → 상세·수정·재삭제 404, 사업자번호 재사용 가능 / 감사 로그 세 줄 (T08-01b)")
    void adminChangesStatusAndDeletes() throws Exception {
        String businessNo = randomBusinessNo();
        long id = id(create("""
                {"salonName":"폐업 예정","businessNo":"%s","region":"%s"}""".formatted(businessNo, region))
                .andExpect(status().isCreated()).andReturn());

        mockMvc.perform(patch("/api/v1/customers/" + id).with(csrf()).cookie(user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/customers/" + id).with(csrf()).cookie(user))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/customers/" + id).with(csrf()).cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        mockMvc.perform(get("/api/v1/customers").param("region", region).param("status", "INACTIVE").cookie(user))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete("/api/v1/customers/" + id).with(csrf()).cookie(admin))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/customers/" + id).cookie(admin))
                .andExpect(status().isNotFound());
        update(id, """
                {"salonName":"되살리기","region":"%s"}""".formatted(region))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/customers/" + id).with(csrf()).cookie(admin))
                .andExpect(status().isNotFound());
        create("""
                {"salonName":"재개업","businessNo":"%s","region":"%s"}""".formatted(businessNo, region))
                .andExpect(status().isCreated());

        // 감사 로그 (T08-01b): 등록·상태 변경·삭제 세 줄 — 일반 사용자 403·삭제 뒤 404 는 기록 없음
        assertThat(audits(id)).containsExactly("CREATE", "UPDATE", "DELETE");
        assertThat(jdbc.queryForObject("SELECT detail #>> '{changes,status,after}' FROM audit_log WHERE target_type = 'CUSTOMER' "
                + "AND target_id = ? AND action = 'UPDATE'", String.class, id)).isEqualTo("INACTIVE");
    }

    // ===== 도우미 =====

    /** 거래처의 감사 로그 행위 (기록 순) */
    private List<String> audits(long customerId) {
        return jdbc.queryForList("SELECT action FROM audit_log WHERE target_type = 'CUSTOMER' AND target_id = ? ORDER BY audit_id",
                String.class, customerId);
    }

    private ResultActions update(long id, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/customers/" + id).with(csrf()).cookie(user)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static long id(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.customerId")).longValue();
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/customers").with(csrf()).cookie(user)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String minimal(String salonName, String ownerName) {
        return """
                {"salonName":"%s","ownerName":"%s","region":"%s"}""".formatted(salonName, ownerName, region);
    }

    private static String code(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.customerCode");
    }

    private static String randomBusinessNo() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
    }

    private static String dashed(String businessNo) {
        return businessNo.substring(0, 3) + "-" + businessNo.substring(3, 5) + "-" + businessNo.substring(5);
    }

    private String createUser(UserRole role) {
        String loginId = "ci" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UserInsertParam param = new UserInsertParam(loginId, passwordEncoder.encode(PASSWORD), "거래처테스트", role, false, null, null);
        userMapper.insert(param);
        redisKeys.add("auth:user-sessions:" + param.getUserId());
        return loginId;
    }

    private ResultActions login(String loginId) throws Exception {
        String ip = "ci-" + UUID.randomUUID();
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
