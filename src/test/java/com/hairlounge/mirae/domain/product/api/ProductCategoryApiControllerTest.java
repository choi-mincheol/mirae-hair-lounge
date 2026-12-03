package com.hairlounge.mirae.domain.product.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryUpdateRequest;
import com.hairlounge.mirae.domain.product.service.ProductCategoryCommandService;
import com.hairlounge.mirae.domain.product.service.ProductCategoryQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link ProductCategoryApiController} 테스트 — 조회·등록·수정·삭제, 권한, 입력 검증. (T03-01, {@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(ProductCategoryApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class ProductCategoryApiControllerTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.ofHours(9));
    private static final String CREATE_BODY = "{\"categoryCode\":\"TRT\",\"categoryName\":\"트리트먼트\",\"sortOrder\":80}";
    private static final String UPDATE_BODY = "{\"categoryName\":\"트리트먼트\",\"sortOrder\":80,\"active\":false}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductCategoryQueryService queryService;
    @MockitoBean
    private ProductCategoryCommandService commandService;
    @MockitoBean
    private AuthSessionService authSessionService;

    // ===== 조회 (로그인 사용자 모두) =====

    @Test
    @DisplayName("목록: 일반 사용자도 200 + 배열(페이지 없음), 기본은 전체(active=false)")
    void listForUser() throws Exception {
        given(queryService.list(false)).willReturn(List.of(response(1L, "PRM", "파마약", 3)));

        mockMvc.perform(get("/api/v1/product-categories").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].categoryId").value(1))
                .andExpect(jsonPath("$[0].categoryCode").value("PRM"))
                .andExpect(jsonPath("$[0].categoryName").value("파마약"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].productCount").value(3))
                .andExpect(jsonPath("$.content").doesNotExist());
    }

    @Test
    @DisplayName("목록: active=true 면 사용 중만 요청 / 잘못된 값(abc)은 400")
    void listActiveOnly() throws Exception {
        given(queryService.list(true)).willReturn(List.of());

        mockMvc.perform(get("/api/v1/product-categories").param("active", "true").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk());
        verify(queryService).list(true);
        mockMvc.perform(get("/api/v1/product-categories").param("active", "abc").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("상세: 200 / 없는 카테고리 404 CATEGORY_NOT_FOUND (ProblemDetail)")
    void detail() throws Exception {
        given(queryService.detail(2L)).willReturn(response(2L, "CLR", "염모제", 0));
        given(queryService.detail(99L)).willThrow(new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));

        mockMvc.perform(get("/api/v1/product-categories/2").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryCode").value("CLR"));
        mockMvc.perform(get("/api/v1/product-categories/99").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json;charset=UTF-8"))
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    @DisplayName("비로그인: 조회 401 — 서비스 호출 안 함")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/v1/product-categories")).andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    // ===== 등록 =====

    @Test
    @DisplayName("등록: 201 + Location + 상세, 등록자 = 로그인한 관리자, 요청 값을 서비스에 그대로 전달")
    void create() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(response(9L, "TRT", "트리트먼트", 0));

        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/product-categories/9"))
                .andExpect(jsonPath("$.categoryId").value(9))
                .andExpect(jsonPath("$.categoryCode").value("TRT"));
        verify(commandService).create(1L, new ProductCategoryCreateRequest("TRT", "트리트먼트", 80));
    }

    @Test
    @DisplayName("등록 입력 오류 400 + errors[].field: 소문자·1자·6자·숫자 코드, 빈 이름, 51자 이름, 정렬 -1·10000·없음 — 서비스 호출 안 함")
    void createValidation() throws Exception {
        String[][] cases = {
                {"{\"categoryCode\":\"trt\",\"categoryName\":\"이름\",\"sortOrder\":1}", "categoryCode"},
                {"{\"categoryCode\":\"T\",\"categoryName\":\"이름\",\"sortOrder\":1}", "categoryCode"},
                {"{\"categoryCode\":\"TRTABC\",\"categoryName\":\"이름\",\"sortOrder\":1}", "categoryCode"},
                {"{\"categoryCode\":\"T1\",\"categoryName\":\"이름\",\"sortOrder\":1}", "categoryCode"},
                {"{\"categoryName\":\"이름\",\"sortOrder\":1}", "categoryCode"},
                {"{\"categoryCode\":\"TRT\",\"categoryName\":\"  \",\"sortOrder\":1}", "categoryName"},
                {"{\"categoryCode\":\"TRT\",\"categoryName\":\"" + "가".repeat(51) + "\",\"sortOrder\":1}", "categoryName"},
                {"{\"categoryCode\":\"TRT\",\"categoryName\":\"이름\",\"sortOrder\":-1}", "sortOrder"},
                {"{\"categoryCode\":\"TRT\",\"categoryName\":\"이름\",\"sortOrder\":10000}", "sortOrder"},
                {"{\"categoryCode\":\"TRT\",\"categoryName\":\"이름\"}", "sortOrder"},
        };
        for (String[] c : cases) {
            mockMvc.perform(post("/api/v1/product-categories").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.errors[*].field", hasItem(c[1])));
        }
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("등록 중복: 409 CATEGORY_CODE_DUPLICATED / CATEGORY_NAME_DUPLICATED")
    void createConflict() throws Exception {
        given(commandService.create(eq(1L), any()))
                .willThrow(new BusinessException(ErrorCode.CATEGORY_CODE_DUPLICATED))
                .willThrow(new BusinessException(ErrorCode.CATEGORY_NAME_DUPLICATED));

        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_CODE_DUPLICATED"));
        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NAME_DUPLICATED"));
    }

    // ===== 수정 =====

    @Test
    @DisplayName("수정: 200 + 상세, 요청에 코드를 넣어도 서비스에는 이름·정렬·사용 여부만 전달된다")
    void update() throws Exception {
        given(commandService.update(eq(1L), eq(3L), any())).willReturn(response(3L, "CLR", "트리트먼트", 0));

        mockMvc.perform(put("/api/v1/product-categories/3").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryCode\":\"XYZ\",\"categoryName\":\"트리트먼트\",\"sortOrder\":80,\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryCode").value("CLR"));
        verify(commandService).update(1L, 3L, new ProductCategoryUpdateRequest("트리트먼트", 80, false));
    }

    @Test
    @DisplayName("수정 입력 오류 400: 사용 여부 없음, 빈 이름 — 서비스 호출 안 함 / 없는 카테고리 404")
    void updateValidationAndMissing() throws Exception {
        mockMvc.perform(put("/api/v1/product-categories/3").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"categoryName\":\"이름\",\"sortOrder\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("active")));
        mockMvc.perform(put("/api/v1/product-categories/3").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"categoryName\":\"\",\"sortOrder\":1,\"active\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("categoryName")));
        verifyNoInteractions(commandService);

        given(commandService.update(eq(1L), eq(99L), any())).willThrow(new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        mockMvc.perform(put("/api/v1/product-categories/99").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    // ===== 삭제 =====

    @Test
    @DisplayName("삭제: 204 본문 없음 / 상품이 연결된 카테고리 409 CATEGORY_IN_USE")
    void deleteCategory() throws Exception {
        mockMvc.perform(delete("/api/v1/product-categories/5").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(commandService).delete(1L, 5L);

        willThrow(new BusinessException(ErrorCode.CATEGORY_IN_USE)).given(commandService).delete(1L, 1L);
        mockMvc.perform(delete("/api/v1/product-categories/1").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"));
    }

    // ===== 변경 권한 =====

    @Test
    @DisplayName("변경 권한: 일반 사용자의 등록·수정·삭제 403 ACCESS_DENIED, 비로그인 401, CSRF 토큰 없으면 403 — 서비스 호출 안 함")
    void writeRequiresAdmin() throws Exception {
        mockMvc.perform(post("/api/v1/product-categories").with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(put("/api/v1/product-categories/3").with(csrf()).with(authentication(as(UserRole.USER)))
                .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/product-categories/3").with(csrf()).with(authentication(as(UserRole.USER))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/product-categories").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/product-categories").with(authentication(as(UserRole.ADMIN)))
                .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)).andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    private static ProductCategoryResponse response(long id, String code, String name, long productCount) {
        return new ProductCategoryResponse(id, code, name, 10, true, productCount, T, T);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
