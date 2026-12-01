package com.hairlounge.mirae.global.error;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link GlobalExceptionHandler} 테스트. (T00-03, DB 중복 키 409 는 T00-04)
 *
 * <p>아직 실제 도메인 API 가 없으므로, 테스트 전용 컨트롤러({@link TestApiController})가 각종 예외를 일으키게 하고
 * 응답이 ProblemDetail 규격(docs/02-architecture.md 5장)과 ISMS W-6(내부 정보 비노출)을 지키는지 확인한다.</p>
 *
 * <p>인증 정책(SecurityConfig)은 T01-04 에서 작성하므로, 여기서는 {@link WithMockUser} 로 인증된 사용자를 가정한다.</p>
 */
@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestApiController.class)
@Import(GlobalExceptionHandlerTest.TestApiController.class)
@WithMockUser
class GlobalExceptionHandlerTest {

    private static final String BASE = "/api/test/errors";

    /** 기대 Content-Type — charset 까지 비교해 한글 깨짐 회귀를 막는다 (spring.servlet.encoding.force 적용 확인) */
    private static final String PROBLEM_JSON_UTF8 = "application/problem+json;charset=UTF-8";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("BusinessException 은 오류 코드의 상태와 ProblemDetail 규격 필드로 응답한다")
    void businessExceptionReturnsProblemDetail() throws Exception {
        mockMvc.perform(get(BASE + "/business").queryParam("keyword", "홍길동"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(PROBLEM_JSON_UTF8))
                .andExpect(jsonPath("$.type").value("/problems/resource-not-found"))
                .andExpect(jsonPath("$.title").value("대상 없음"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("요청한 대상을 찾을 수 없습니다."))
                // instance 는 경로만 — 쿼리스트링(검색어 등 개인정보 가능)은 포함하지 않는다
                .andExpect(jsonPath("$.instance").value(BASE + "/business"))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.errors", hasSize(0)))
                .andExpect(content().string(not(containsString("홍길동"))));
    }

    @Test
    @DisplayName("BusinessException 에 상세 문구를 지정하면 그 문구가 detail 로 응답된다")
    void businessExceptionWithCustomDetail() throws Exception {
        mockMvc.perform(get(BASE + "/business-custom-detail"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("재고가 부족합니다. 남은 수량: 3"));
    }

    @Test
    @DisplayName("@Valid 본문 검증 실패는 400 이며 errors[] 에 필드별 사유를 담고, 입력값은 노출하지 않는다")
    void requestBodyValidationFailure() throws Exception {
        // name 공백, price 음수, password 8자 미만 → 3개 필드 모두 실패
        String body = """
                {"name": "", "price": -1, "password": "pw-12"}
                """;

        mockMvc.perform(post(BASE + "/validation").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM_JSON_UTF8))
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors", hasSize(3)))
                .andExpect(jsonPath("$.errors[*].field", hasItems("name", "price", "password")))
                .andExpect(jsonPath("$.errors[0].reason").isNotEmpty())
                // 입력값(rejectedValue)은 응답에 없어야 한다 — 비밀번호 원문 노출 방지
                .andExpect(jsonPath("$.errors[0].rejectedValue").doesNotExist())
                .andExpect(content().string(not(containsString("pw-12"))));
    }

    @Test
    @DisplayName("JSON 형식이 잘못되면 400 이며 파서 내부 메시지는 노출하지 않는다")
    void malformedJson() throws Exception {
        mockMvc.perform(post(BASE + "/validation").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("입력값을 확인해 주세요."))
                .andExpect(content().string(not(containsString("JSON"))))
                .andExpect(content().string(not(containsString("Exception"))));
    }

    @Test
    @DisplayName("경로 변수 타입이 맞지 않으면 400 이며 detail 에 입력값·변환 내부 메시지를 되돌려 주지 않는다")
    void pathVariableTypeMismatch() throws Exception {
        // Spring 기본 detail 은 "Failed to convert 'itemId' with value: 'abc-zz'" 처럼 입력값과 내부 메시지를 담는다.
        // (입력값은 경로 자체이므로 instance 에는 포함되는 것이 정상 — detail 만 검증한다)
        mockMvc.perform(get(BASE + "/items/abc-zz"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("입력값을 확인해 주세요."))
                .andExpect(jsonPath("$.detail", not(containsString("abc-zz"))))
                .andExpect(content().string(not(containsString("Failed to convert"))));
    }

    @Test
    @DisplayName("필수 요청 파라미터가 없으면 400 으로 응답한다")
    void missingRequestParameter() throws Exception {
        mockMvc.perform(get(BASE + "/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("파라미터 제약(@Min) 위반은 400 이며 errors[] 에 파라미터 이름을 담는다")
    void requestParameterConstraintViolation() throws Exception {
        mockMvc.perform(get(BASE + "/search").queryParam("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].reason").isNotEmpty());
    }

    @Test
    @DisplayName("예상하지 못한 예외는 500 INTERNAL_ERROR 이며 예외 메시지·클래스명·스택트레이스를 노출하지 않는다")
    void unexpectedExceptionHidesInternals() throws Exception {
        mockMvc.perform(get(BASE + "/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(PROBLEM_JSON_UTF8))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."))
                .andExpect(content().string(not(containsString("secret-value"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(content().string(not(containsString("at com.hairlounge"))));
    }

    @Test
    @DisplayName("DB 유일 제약 위반(DuplicateKeyException)은 409 DUPLICATE_RESOURCE 이며 제약조건명·SQL·입력값을 노출하지 않는다")
    void duplicateKeyReturnsConflict() throws Exception {
        mockMvc.perform(get(BASE + "/duplicate-key"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(PROBLEM_JSON_UTF8))
                .andExpect(jsonPath("$.type").value("/problems/duplicate-resource"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                .andExpect(jsonPath("$.detail").value("이미 등록된 데이터입니다. 입력값을 확인해 주세요."))
                // 실제 PostgreSQL 오류 메시지에 들어 있는 정보가 응답에 새어 나가지 않아야 한다
                .andExpect(content().string(not(containsString("uk_product_code"))))
                .andExpect(content().string(not(containsString("INSERT INTO"))))
                .andExpect(content().string(not(containsString("PRM-001"))))
                .andExpect(content().string(not(containsString("DuplicateKeyException"))));
    }

    @Test
    @DisplayName("인가 예외는 500 으로 삼키지 않고 Spring Security 에 위임되어 403 으로 응답한다")
    void accessDeniedIsDelegatedToSecurity() throws Exception {
        mockMvc.perform(get(BASE + "/access-denied"))
                .andExpect(status().isForbidden());
    }

    /**
     * 테스트 전용 API 컨트롤러. 각 메서드는 특정 예외 상황을 재현한다.
     * (테스트 클래스 내부 클래스라 일반 컴포넌트 스캔에서는 제외되고, 이 테스트에서만 {@link Import} 로 등록된다)
     */
    @RestController
    @RequestMapping(BASE)
    static class TestApiController {

        @GetMapping("/business")
        void business(@RequestParam(required = false) String keyword) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        @GetMapping("/business-custom-detail")
        void businessCustomDetail() {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "재고가 부족합니다. 남은 수량: 3");
        }

        @PostMapping("/validation")
        void validation(@Valid @RequestBody SampleRequest request) {
            // 검증을 통과하면 아무것도 하지 않는다.
        }

        @GetMapping("/items/{itemId}")
        void item(@PathVariable Long itemId) {
            // 타입 변환(Long) 실패만 확인한다.
        }

        @GetMapping("/search")
        void search(@RequestParam @Min(1) int page) {
            // 필수 파라미터 누락, @Min 위반만 확인한다.
        }

        @GetMapping("/unexpected")
        void unexpected() {
            // 실제 장애에서 예외 메시지에 접속 정보가 섞이는 상황을 흉내 낸다.
            throw new IllegalStateException("DB 접속 실패: password=secret-value");
        }

        @GetMapping("/duplicate-key")
        void duplicateKey() {
            // MyBatis 가 PostgreSQL 23505(unique_violation)를 변환해 던지는 예외와 같은 형태의 메시지를 흉내 낸다.
            throw new DuplicateKeyException("### SQL: INSERT INTO product (product_code) VALUES (?) "
                    + "### Cause: ERROR: duplicate key value violates unique constraint \"uk_product_code\" "
                    + "Detail: Key (product_code)=(PRM-001) already exists.");
        }

        @GetMapping("/access-denied")
        void accessDenied() {
            throw new AccessDeniedException("권한 없음");
        }
    }

    /** 본문 검증용 요청 DTO */
    record SampleRequest(
            @NotBlank String name,
            @Min(0) int price,
            @Size(min = 8) String password) {
    }
}
