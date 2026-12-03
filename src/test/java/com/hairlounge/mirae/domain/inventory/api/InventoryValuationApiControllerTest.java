package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.inventory.dto.InventoryValuationResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link InventoryValuationApiController} 테스트 — 재고 금액은 관리자만 (A안: {@code @PreAuthorize} + 서비스 재검사). (T05-04)
 */
@WebMvcTest(InventoryValuationApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class InventoryValuationApiControllerTest {

    private static final String URL = "/api/v1/inventory-valuations/current";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("관리자: 200 {totalValue, stockedSkuCount}, 서비스에 관리자 여부 true")
    void admin() throws Exception {
        given(queryService.valuation(true)).willReturn(new InventoryValuationResponse(new BigDecimal("4320000"), 12));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalValue").value(4320000))
                .andExpect(jsonPath("$.stockedSkuCount").value(12));
    }

    @Test
    @DisplayName("일반 사용자 403 ACCESS_DENIED / 비로그인 401 — 서비스 호출 안 함")
    void forbidden() throws Exception {
        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
