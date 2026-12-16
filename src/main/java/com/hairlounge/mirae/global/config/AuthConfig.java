package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.domain.auth.service.AuthProperties;
import com.hairlounge.mirae.domain.user.service.InitialAdminProperties;
import com.hairlounge.mirae.global.security.SessionIdCookieSerializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;

/**
 * 계정·인증 관련 설정.
 * <ul>
 *   <li>{@code mirae.auth.*} — 로그인·세션 정책 (T01-03)</li>
 *   <li>{@code mirae.init-admin.*} — 초기 관리자 계정 (T01-07)</li>
 *   <li>로그인 세션 쿠키 {@value #SESSION_COOKIE} 속성 (T11-01)</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AuthProperties.class, InitialAdminProperties.class})
public class AuthConfig {

    /** 로그인 세션 쿠키 이름 — 세션 자체는 DB(spring_session)에 있고 쿠키에는 세션 ID(Base64)만 간다 */
    public static final String SESSION_COOKIE = "MIRAE_SID";

    /**
     * 로그인 세션 쿠키 속성 (T11-01, docs/02-architecture.md 4.2, ISMS W-3·W-4 — 불변 규칙).
     *
     * <p>Spring Boot 의 {@code server.servlet.session.cookie.*} 설정 대신 코드로 정한다. Boot 는 실행 방식에 따라
     * (내장 서버 / MockMvc 같은 서블릿 컨텍스트가 미리 있는 환경) 다른 경로로 쿠키를 설정해, 테스트에서는 그 설정이 적용되지 않고
     * 기본 쿠키({@code SESSION}, HttpOnly·SameSite 없음)가 나갔다. 코드로 두면 어디서나 같은 쿠키가 나간다.</p>
     * <ul>
     *   <li>HttpOnly — JS({@code document.cookie})로 읽을 수 없음 → XSS 가 나도 세션 ID 탈취 불가</li>
     *   <li>SameSite=Strict — 다른 사이트에서 시작된 요청에는 쿠키를 보내지 않음 → CSRF 1차 방어</li>
     *   <li>Secure — {@code mirae.auth.cookie-secure} (루프백 HTTP 운영이라 false, HTTPS 도입 시 true)</li>
     *   <li>Path=/, Max-Age 없음 → 세션 쿠키 (브라우저를 닫으면 사라짐 — 공용 PC 에 로그인 상태가 남지 않음)</li>
     *   <li>읽을 때 세션 ID 형식(UUID)이 아닌 값은 버린다 — 조작된 쿠키로 DB 오류(500)를 내지 못하게 ({@link SessionIdCookieSerializer})</li>
     * </ul>
     */
    @Bean
    CookieSerializer sessionCookieSerializer(AuthProperties properties) {
        SessionIdCookieSerializer serializer = new SessionIdCookieSerializer();
        serializer.setCookieName(SESSION_COOKIE);
        serializer.setUseHttpOnlyCookie(true);
        serializer.setSameSite("Strict");
        serializer.setUseSecureCookie(properties.cookieSecure());
        serializer.setCookiePath("/");
        serializer.setCookieMaxAge(-1);
        return serializer;
    }
}
