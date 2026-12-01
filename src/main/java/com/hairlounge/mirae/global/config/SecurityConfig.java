package com.hairlounge.mirae.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Spring Security 설정. (T00-06: 보안 헤더 — 2026-12-01 승인)
 *
 * <p><b>현재 범위:</b> 모든 응답(화면·API·오류 페이지·정적 파일)에 보안 헤더를 붙인다. (ISMS W-5, docs/05-security-isms.md)</p>
 *
 * <p><b>인증·인가·CSRF 는 아직 Spring Boot 기본 동작을 그대로 유지한다.</b>
 * (모든 요청 인증 필요, 기본 로그인 폼, HTTP Basic, 세션 기반 CSRF)
 * → JWT 쿠키 인증, URL/메서드 권한, 401/403 ProblemDetail, {@code /error}·정적 파일 허용은 T01-04 에서 이 클래스에 작성한다.</p>
 *
 * <p><b>보안 헤더와 막는 공격</b></p>
 * <ul>
 *   <li>{@code Content-Security-Policy}: 우리 서버(self)의 파일만 실행·로드 허용 → 외부 스크립트 주입, <b>인라인 스크립트 실행(XSS)</b>,
 *       외부로의 데이터 전송, 다른 사이트에 끼워 넣기를 브라우저가 차단한다. 그래서 템플릿에 인라인 script/style/onclick 을 쓰지 않는다.
 *       (TemplateSecurityRulesTest 가 빌드 시 검사)</li>
 *   <li>{@code X-Frame-Options: DENY}: 다른 사이트가 이 화면을 iframe 으로 몰래 띄워 클릭을 유도하는 공격(클릭재킹) 차단
 *       (CSP frame-ancestors 를 모르는 구형 브라우저용)</li>
 *   <li>{@code X-Content-Type-Options: nosniff}: 브라우저가 파일 형식을 추측해 텍스트를 스크립트로 실행하는 것을 차단</li>
 *   <li>{@code Referrer-Policy: same-origin}: 외부 사이트로 이동할 때 내부 주소(검색어 등 개인정보 포함 가능)를 보내지 않음</li>
 *   <li>{@code Permissions-Policy}: 쓰지 않는 브라우저 기능(카메라·마이크·위치·결제)을 아예 꺼 둠</li>
 * </ul>
 *
 * <p>HSTS(HTTPS 강제)는 HTTPS 를 쓰지 않는 개인 PC 루프백 운영이라 적용하지 않는다. (HTTPS 도입 시 추가)</p>
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /**
     * Content-Security-Policy 정책.
     * <ul>
     *   <li>{@code default-src 'self'}: 별도 지정이 없는 모든 자원은 우리 서버에서만</li>
     *   <li>{@code script-src / style-src 'self'}: 인라인 스크립트·스타일 금지 (외부 CDN 미사용, ISMS W-10)</li>
     *   <li>{@code connect-src 'self'}: fetch(api.js)는 우리 서버 API 로만 → 탈취한 데이터를 외부로 보내는 것 차단</li>
     *   <li>{@code object-src 'none'}: 플래시 등 플러그인 차단 / {@code base-uri 'self'}: base 태그로 경로 바꿔치기 차단</li>
     *   <li>{@code form-action 'self'}: 폼을 외부 주소로 제출하지 못하게 / {@code frame-ancestors 'none'}: 다른 사이트에 끼워 넣기 금지</li>
     * </ul>
     */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            "img-src 'self'",
            "font-src 'self'",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    /** 사용하지 않는 브라우저 기능 차단 */
    static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=(), payment=()";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // ===== 인증·인가: Spring Boot 기본 동작 유지 (T01-04 에서 JWT 쿠키 방식으로 교체) =====
                .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                .formLogin(Customizer.withDefaults())
                .httpBasic(Customizer.withDefaults())
                // CSRF 는 기본값(활성, 세션 저장)을 그대로 쓴다 — 화면은 layout 의 <meta name="_csrf"> 로 api.js 에 토큰을 넘긴다

                // ===== 보안 헤더 (T00-06, ISMS W-5) =====
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy(PERMISSIONS_POLICY)));
        return http.build();
    }
}
