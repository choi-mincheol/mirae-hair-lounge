package com.hairlounge.mirae;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 애플리케이션 기본 구성 검증 테스트. (T00-02)
 *
 * <p>검증 목적</p>
 * <ul>
 *   <li>스프링 컨텍스트가 오류 없이 기동되는지 (설정 파일, 빈 구성 이상 여부)</li>
 *   <li>Actuator 는 health 만 노출되고, 그 외 관리 엔드포인트(env 등)는 노출되지 않는지 (ISMS W-9)</li>
 * </ul>
 *
 * <p>참고: 인증 정책(SecurityConfig)은 T01-04 에서 작성한다. 그 전까지는 Spring Security 기본값(전체 인증 필요)이
 * 적용되므로, 엔드포인트 노출 여부만 확인하기 위해 {@link WithMockUser} 로 인증된 사용자를 가정한다.</p>
 *
 * <p>DB: 앱 전체를 띄우므로 DB 접속과 Flyway 마이그레이션이 함께 실행된다. → 테스트용 embedded PostgreSQL 사용 (T00-04)</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class MiraeApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("스프링 컨텍스트가 정상적으로 기동된다")
    void contextLoads() {
        // 컨텍스트 로딩에 실패하면 이 테스트 자체가 실패하므로 별도 검증 코드는 필요 없다.
    }

    @Test
    @WithMockUser
    @DisplayName("Actuator health 엔드포인트는 노출되어 200 을 반환한다")
    void healthEndpointIsExposed() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser
    @DisplayName("health 외의 Actuator 엔드포인트(env)는 노출되지 않아 404 를 반환한다")
    void envEndpointIsNotExposed() throws Exception {
        // env 엔드포인트는 환경변수(비밀 값 포함 가능)를 보여주므로 절대 노출되면 안 된다.
        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser
    @DisplayName("일반 JSON 응답의 Content-Type 에 charset=UTF-8 이 붙는다 (spring.servlet.encoding 설정 적용 확인)")
    void jsonResponseDeclaresUtf8Charset() throws Exception {
        // 회귀 방지 (T00-03): Spring Boot 4 에서 인코딩 설정 키가 server.servlet.encoding → spring.servlet.encoding 으로
        // 이동했고, 옛 키는 오류 없이 무시되어 JSON 응답에 charset 이 빠지고 브라우저에서 한글이 깨졌다.
        // 설정 키가 다시 틀어지면 이 테스트가 실패한다.
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsStringIgnoringCase("charset=UTF-8")));
    }
}
