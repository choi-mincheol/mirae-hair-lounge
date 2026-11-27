package com.hairlounge.mirae.global.error;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * {@link GlobalErrorController} 테스트. (T00-03)
 *
 * <p>MockMvc 는 서블릿 컨테이너의 error dispatch(/error 로 다시 보내기)를 하지 않으므로,
 * 컨테이너가 넣어 주는 오류 요청 속성(상태 코드, 원래 경로, 예외)을 직접 넣어 /error 를 호출한다.
 * 실제 컨테이너 동작은 {@link ErrorDispatchIntegrationTest} 에서 확인한다.</p>
 */
@WebMvcTest(GlobalErrorController.class)
@WithMockUser
class GlobalErrorControllerTest {

    /** 기대 Content-Type — error dispatch 응답은 GlobalErrorController 가 charset 을 직접 지정한다 */
    private static final String PROBLEM_JSON_UTF8 = "application/problem+json;charset=UTF-8";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("API 경로의 404 는 ProblemDetail(RESOURCE_NOT_FOUND)로 응답한다")
    void apiNotFound() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/v1/unknown-resources"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(PROBLEM_JSON_UTF8))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.type").value("/problems/resource-not-found"))
                .andExpect(jsonPath("$.instance").value("/api/v1/unknown-resources"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("API 경로의 405 는 ProblemDetail(METHOD_NOT_ALLOWED)로 응답한다")
    void apiMethodNotAllowed() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 405)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/v1/products"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("API 경로의 500 은 INTERNAL_ERROR 로 응답하고 예외 메시지를 노출하지 않는다")
    void apiServerErrorHidesInternals() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/v1/products")
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION,
                                new IllegalStateException("필터 오류: token=secret-token")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("secret-token"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    @DisplayName("원래 요청이 POST 여도 /error 는 메서드와 무관하게 처리한다")
    void handlesAnyHttpMethod() throws Exception {
        mockMvc.perform(post("/error").with(csrf())
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 400)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/v1/products"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("화면 경로의 404 는 공통 오류 페이지(error/4xx)를 보여준다")
    void screenNotFoundRendersErrorPage() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/prodcts"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/4xx"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("대상 없음")))
                .andExpect(content().string(containsString("요청한 대상을 찾을 수 없습니다.")))
                // 템플릿의 개발용 주석(내부 클래스명 등)은 파서 주석이라 렌더링 결과에 남지 않아야 한다 (ISMS W-6)
                .andExpect(content().string(not(containsString("GlobalErrorController"))))
                .andExpect(content().string(not(containsString("ISMS"))));
    }

    @Test
    @DisplayName("화면 경로의 500 은 error/5xx 페이지를 보여주고 예외 메시지를 노출하지 않는다")
    void screenServerErrorRendersErrorPage() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/products")
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION,
                                new IllegalStateException("SELECT * FROM app_user password=secret-sql")))
                .andExpect(status().isInternalServerError())
                .andExpect(view().name("error/5xx"))
                .andExpect(content().string(containsString("서버 오류")))
                .andExpect(content().string(not(containsString("GlobalErrorController"))))
                .andExpect(content().string(not(containsString("secret-sql"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    @DisplayName("/error 를 직접 열면(오류 정보 없음) 404 오류 페이지로 응답한다")
    void directAccessIsNotFound() throws Exception {
        mockMvc.perform(get("/error"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/4xx"));
    }
}
