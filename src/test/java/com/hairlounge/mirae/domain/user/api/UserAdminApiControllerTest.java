package com.hairlounge.mirae.domain.user.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.TemporaryPasswordResponse;
import com.hairlounge.mirae.domain.user.dto.UserCreateRequest;
import com.hairlounge.mirae.domain.user.dto.UserCreateResponse;
import com.hairlounge.mirae.domain.user.dto.UserDetailResponse;
import com.hairlounge.mirae.domain.user.dto.UserUpdateRequest;
import com.hairlounge.mirae.domain.user.dto.UserSummaryResponse;
import com.hairlounge.mirae.domain.user.service.UserCommandService;
import com.hairlounge.mirae.domain.user.service.UserQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link UserAdminApiController} 테스트 — 목록·상세(T02-01), 등록·수정·비밀번호 초기화(T02-02). ( {@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(UserAdminApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class UserAdminApiControllerTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 1, 9, 10, 0, 0, ZoneOffset.ofHours(9));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserQueryService userQueryService;
    @MockitoBean
    private UserCommandService userCommandService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("목록: 200 + 공통 페이지 응답(content·page·size·totalElements·totalPages), 조건을 서비스에 그대로 전달")
    void list() throws Exception {
        UserSummaryResponse row = new UserSummaryResponse(1L, "admin", "최대표", UserRole.ADMIN, UserStatus.ACTIVE, false, T, T);
        given(userQueryService.search(eq("최대"), eq(UserRole.ADMIN), eq(UserStatus.ACTIVE), eq(90), eq(new PageRequest(1, 10)),
                eq("loginId,desc"))).willReturn(PageResponse.of(List.of(row), new PageRequest(1, 10), 11));

        mockMvc.perform(get("/api/v1/users").with(authentication(as(UserRole.ADMIN)))
                        .param("keyword", "최대").param("role", "ADMIN").param("status", "ACTIVE").param("inactiveDays", "90")
                        .param("page", "1").param("size", "10").param("sort", "loginId,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].loginId").value("admin"))
                .andExpect(jsonPath("$.content[0].userName").value("최대표"))
                .andExpect(jsonPath("$.content[0].role").value("ADMIN"))
                .andExpect(jsonPath("$.content[0].lastLoginAt").value("2026-12-01T09:10:00+09:00"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    @DisplayName("목록 기본값: page=0, size=20, 조건·정렬 없음")
    void listDefaults() throws Exception {
        given(userQueryService.search(any(), any(), any(), any(), any(), any()))
                .willReturn(PageResponse.of(List.of(), new PageRequest(0, 20), 0));

        mockMvc.perform(get("/api/v1/users").with(authentication(as(UserRole.ADMIN)))).andExpect(status().isOk());

        verify(userQueryService).search(isNull(), isNull(), isNull(), isNull(), eq(new PageRequest(0, 20)), isNull());
    }

    @Test
    @DisplayName("잘못된 입력은 400: 없는 역할 값, size 101, page -1, 검색어 51자, 미접속 일수 0 — 서비스 호출 안 함")
    void listBadInput() throws Exception {
        for (String[] param : new String[][]{{"role", "BOSS"}, {"size", "101"}, {"page", "-1"}, {"keyword", "가".repeat(51)},
                {"inactiveDays", "0"}, {"size", "abc"}}) {
            mockMvc.perform(get("/api/v1/users").with(authentication(as(UserRole.ADMIN))).param(param[0], param[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(userQueryService);
    }

    @Test
    @DisplayName("허용되지 않은 정렬: 400 + errors[0].field=sort")
    void listBadSort() throws Exception {
        given(userQueryService.search(any(), any(), any(), any(), any(), anyString())).willThrow(new BusinessException(
                ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail("sort", "정렬은 loginId, userName, lastLoginAt, createdAt 중 하나"))));

        mockMvc.perform(get("/api/v1/users").with(authentication(as(UserRole.ADMIN))).param("sort", "password_hash"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    @Test
    @DisplayName("상세: 200 + 응답에 passwordHash 없음 / 없는 사용자 404 USER_NOT_FOUND")
    void detail() throws Exception {
        given(userQueryService.detail(7L)).willReturn(new UserDetailResponse(7L, "user07", "김직원", UserRole.USER,
                UserStatus.LOCKED, 5, T, true, T, T, T, T));
        given(userQueryService.detail(8L)).willThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

        mockMvc.perform(get("/api/v1/users/7").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value("user07"))
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.failedLoginCount").value(5))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString("bcrypt"))));
        mockMvc.perform(get("/api/v1/users/8").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    @DisplayName("권한: 일반 사용자 403 ACCESS_DENIED, 비로그인 401 — 서비스 호출 안 함 (M02 시나리오 1)")
    void security() throws Exception {
        mockMvc.perform(get("/api/v1/users").with(authentication(as(UserRole.USER))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get("/api/v1/users/7").with(authentication(as(UserRole.USER)))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());
        verifyNoInteractions(userQueryService);
    }

    // ===== T02-02 등록·수정·비밀번호 초기화 =====

    @Test
    @DisplayName("등록: 201 + Location + 임시 비밀번호(1회), 캐시 금지 헤더, 등록자 = 로그인한 관리자")
    void create() throws Exception {
        given(userCommandService.create(eq(1L), any())).willReturn(new UserCreateResponse(9L, "staff01", "Tmp#Pass2345"));

        mockMvc.perform(post("/api/v1/users").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"staff01\",\"userName\":\"김직원\",\"role\":\"USER\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/users/9"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.userId").value(9))
                .andExpect(jsonPath("$.temporaryPassword").value("Tmp#Pass2345"));
        verify(userCommandService).create(1L, new UserCreateRequest("staff01", "김직원", UserRole.USER));
    }

    @Test
    @DisplayName("등록 입력 오류 400: 대문자·3자·특수문자 아이디, 빈 이름, 51자 이름, 역할 없음 — 서비스 호출 안 함")
    void createInvalid() throws Exception {
        for (String body : List.of(
                "{\"loginId\":\"Staff01\",\"userName\":\"김\",\"role\":\"USER\"}",
                "{\"loginId\":\"abc\",\"userName\":\"김\",\"role\":\"USER\"}",
                "{\"loginId\":\"staff-1\",\"userName\":\"김\",\"role\":\"USER\"}",
                "{\"loginId\":\"staff01\",\"userName\":\" \",\"role\":\"USER\"}",
                "{\"loginId\":\"staff01\",\"userName\":\"" + "가".repeat(51) + "\",\"role\":\"USER\"}",
                "{\"loginId\":\"staff01\",\"userName\":\"김\"}",
                "{\"loginId\":\"staff01\",\"userName\":\"김\",\"role\":\"BOSS\"}")) {
            mockMvc.perform(post("/api/v1/users").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(userCommandService);
    }

    @Test
    @DisplayName("등록 아이디 중복: 409 LOGIN_ID_DUPLICATED (M02 시나리오 2)")
    void createDuplicate() throws Exception {
        given(userCommandService.create(eq(1L), any())).willThrow(new BusinessException(ErrorCode.LOGIN_ID_DUPLICATED));

        mockMvc.perform(post("/api/v1/users").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"admin\",\"userName\":\"중복\",\"role\":\"USER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOGIN_ID_DUPLICATED"));
    }

    @Test
    @DisplayName("수정: 200 + 상세 / 마지막 관리자 409 / 공백 이름 400")
    void update() throws Exception {
        given(userCommandService.update(1L, 7L, new UserUpdateRequest(null, null, UserStatus.ACTIVE)))
                .willReturn(new UserDetailResponse(7L, "user07", "김직원", UserRole.USER, UserStatus.ACTIVE, 0, null, false,
                        T, T, T, T));
        given(userCommandService.update(1L, 2L, new UserUpdateRequest(null, UserRole.USER, null)))
                .willThrow(new BusinessException(ErrorCode.LAST_ADMIN_REQUIRED));

        mockMvc.perform(patch("/api/v1/users/7").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.failedLoginCount").value(0));
        mockMvc.perform(patch("/api/v1/users/2").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMIN_REQUIRED"));
        mockMvc.perform(patch("/api/v1/users/7").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userName\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("비밀번호 초기화: 200 + 임시 비밀번호, 캐시 금지 / 본인 계정 409")
    void resetPassword() throws Exception {
        given(userCommandService.resetPassword(1L, 7L)).willReturn(new TemporaryPasswordResponse("Tmp#Pass2345"));
        given(userCommandService.resetPassword(1L, 1L)).willThrow(new BusinessException(ErrorCode.SELF_CHANGE_NOT_ALLOWED));

        mockMvc.perform(put("/api/v1/users/7/password").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.temporaryPassword").value("Tmp#Pass2345"));
        mockMvc.perform(put("/api/v1/users/1/password").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_CHANGE_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("변경 API 권한: 일반 사용자 403, CSRF 토큰 없으면 403 — 서비스 호출 안 함")
    void commandSecurity() throws Exception {
        String body = "{\"loginId\":\"staff01\",\"userName\":\"김\",\"role\":\"USER\"}";
        mockMvc.perform(post("/api/v1/users").with(csrf()).with(authentication(as(UserRole.USER)))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/users/7/password").with(csrf()).with(authentication(as(UserRole.USER))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/users/7").with(csrf()).with(authentication(as(UserRole.USER)))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/users").with(authentication(as(UserRole.ADMIN)))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        verifyNoInteractions(userCommandService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
