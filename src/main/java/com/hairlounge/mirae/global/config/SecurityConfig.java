package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.domain.auth.service.AuthProperties;
import com.hairlounge.mirae.domain.auth.service.ClientInfo;
import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.global.security.AbsoluteSessionTimeoutFilter;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.security.PasswordChangeRequiredFilter;
import com.hairlounge.mirae.global.security.SecurityErrorHandler;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.savedrequest.NullRequestCache;

import java.time.Clock;
import java.util.Map;

/**
 * Spring Security 설정. (T00-06 보안 헤더, T01-01 비밀번호 암호화, T01-03 로그인 API, T01-04 인증·권한 — 2026-12-01 승인,
 * T11-01 세션 로그인으로 전환 — 2026-12-16 승인)
 *
 * <p><b>인증 방식 (T11-01)</b>: 표준 서버 세션. 로그인 API 가 성공하면 {@link LoginSessionManager} 가 세션을 만들어
 * 로그인 사용자({@link LoginUser})를 보안 컨텍스트로 저장하고, 이후 요청은 세션 쿠키 {@code MIRAE_SID} 로 세션(PostgreSQL —
 * Spring Session JDBC)을 찾아 인증한다. Spring 기본 로그인 폼·HTTP Basic·기본 계정은 쓰지 않는다.</p>
 * <ul>
 *   <li>세션은 <b>로그인할 때만</b> 만든다 (생성 정책 NEVER, 요청 캐시 없음) — 로그인 전 화면·실패한 요청은 세션을 만들지 않는다</li>
 *   <li>유휴 30분은 세션 만료, 절대 12시간은 {@link AbsoluteSessionTimeoutFilter}, 동시 2개·강제 종료는 {@link LoginSessionManager}</li>
 * </ul>
 *
 * <p><b>접근 규칙 (ISMS A-10 최소 권한)</b> — 위에서부터 먼저 맞는 규칙 적용</p>
 * <table>
 *   <caption>URL 권한</caption>
 *   <tr><th>대상</th><th>권한</th></tr>
 *   <tr><td>오류 처리(ERROR dispatch, /error)</td><td>누구나 — 로그인 전에도 오류 페이지·ProblemDetail 을 볼 수 있게 (T00-03 이월)</td></tr>
 *   <tr><td>정적 파일(/css, /js, /images, 아이콘), 로그인 화면(GET /login), 로그인 API(POST /api/v1/auth/sessions)</td><td>누구나</td></tr>
 *   <tr><td>상태 확인(GET /actuator/health)</td><td>누구나 — UP/DOWN 만 보이고 상세는 숨김 (운영 점검 스크립트용)</td></tr>
 *   <tr><td>내 정보(/api/v1/users/me/**)</td><td>로그인 사용자</td></tr>
 *   <tr><td>관리자 화면(/admin/**), 사용자 관리 API(/api/v1/users/**)</td><td>ADMIN</td></tr>
 *   <tr><td>감사 로그 조회 API(/api/v1/audit-logs/**), 접속기록 조회 API(/api/v1/login-histories/**)</td>
 *       <td>ADMIN (T08-02·T08-02b, 2026-12-08 승인)</td></tr>
 *   <tr><td>상품 메뉴(M03) 변경 요청 — POST·PUT·PATCH·DELETE /api/v1/product-categories/**, /api/v1/products/**</td>
 *       <td>ADMIN (조회 GET 은 로그인 사용자 — T03-01, 2026-12-03 승인)</td></tr>
 *   <tr><td>거래처 메뉴(M04) 상태 변경·삭제 — PATCH·DELETE /api/v1/customers/**</td>
 *       <td>ADMIN (조회·등록·수정 GET·POST·PUT 은 로그인 사용자 — T04-02, 2026-12-03 승인)</td></tr>
 *   <tr><td>그 밖의 모든 요청</td><td>로그인 사용자</td></tr>
 * </table>
 * 기능별 세부 권한(예: 상품 등록은 ADMIN)은 각 컨트롤러의 {@code @PreAuthorize} 로 지정한다. ({@code @EnableMethodSecurity})
 *
 * <p><b>CSRF (ISMS W-3)</b>: 켜 둔다. 로그인 전 화면에서도 세션을 만들지 않도록 토큰은 쿠키({@code XSRF-TOKEN}, HttpOnly·SameSite=Strict)에 저장하고,
 * 화면은 레이아웃의 {@code <meta name="_csrf">} 로 받아 {@code api.js} 가 헤더에 붙인다. (토큰은 요청마다 마스킹되어 전달)</p>
 *
 * <p><b>비밀번호 변경 강제 (T01-06)</b>: {@link PasswordChangeRequiredFilter} — 첫 로그인·초기화 후 변경 전에는 변경 화면·API 만 허용.</p>
 *
 * <p><b>실패 응답</b>: {@link SecurityErrorHandler} — API 는 401/403 ProblemDetail, 화면은 로그인 화면 이동 / 403 오류 페이지.</p>
 *
 * <p><b>보안 헤더 (ISMS W-5)</b>: CSP·X-Frame-Options·nosniff·Referrer-Policy·Permissions-Policy (T00-06)</p>
 *
 * <p><b>로그아웃</b>: 화면의 POST /logout(폼)과 API DELETE /api/v1/auth/sessions/current 모두 세션 삭제(즉시 무효) + 접속기록.
 * 세션 쿠키는 Spring Session 이 만료시킨다.</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    /** Content-Security-Policy 정책 (T00-06 — 인라인 스크립트·스타일 금지, 외부 자원 차단) */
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

    /** 로그인 API 경로 (인증 없이 허용) */
    static final String LOGIN_API = "/api/v1/auth/sessions";

    /** 상품 메뉴(M03) API 주소 — 변경 요청(POST·PUT·PATCH·DELETE)은 ADMIN 만 (T03-01, 2026-12-03 승인) */
    static final String[] PRODUCT_MENU_APIS = {
            "/api/v1/product-categories", "/api/v1/product-categories/**", "/api/v1/products", "/api/v1/products/**"};

    /** 거래처 메뉴(M04) API 주소 — 상태 변경(PATCH)·삭제(DELETE)만 ADMIN, 등록·수정은 로그인 사용자 (T04-02, 2026-12-03 승인) */
    static final String[] CUSTOMER_MENU_APIS = {"/api/v1/customers", "/api/v1/customers/**"};

    /** 수금 API 주소 (M08) — 삭제(DELETE)만 ADMIN, 조회·등록은 로그인 사용자 (T09-01, 2026-12-09 승인) */
    static final String[] RECEIPT_MENU_APIS = {"/api/v1/receipts", "/api/v1/receipts/**"};

    /** 시스템 관리(M09) API 주소 — 모든 요청 ADMIN (T08-02 감사 로그·T08-02b 접속기록, 2026-12-08 승인). @PreAuthorize 만 두면
     *  일반 사용자가 날짜 형식 오류 등에서 403 대신 400 을 받는다 (S-042) */
    static final String[] SYSTEM_MENU_APIS = {
            "/api/v1/audit-logs", "/api/v1/audit-logs/**", "/api/v1/login-histories", "/api/v1/login-histories/**"};

    /** 사용하지 않는 브라우저 기능 차단 */
    static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=(), payment=()";

    /** BCrypt 강도 — 2^12 회 반복 (≈ 0.2~0.3초) */
    static final int BCRYPT_STRENGTH = 12;

    /** 암호화 방식 식별자 — 해시 앞에 {bcrypt} 로 붙는다 */
    static final String BCRYPT_ID = "bcrypt";

    /**
     * 비밀번호 암호화기. (T01-01, ISMS A-3) BCrypt 하나만 등록 — {@code {noop}}(평문) 등 약한 방식은 받지 않는다.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder(BCRYPT_ID, Map.of(BCRYPT_ID, new BCryptPasswordEncoder(BCRYPT_STRENGTH)));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, LoginSessionManager sessionManager,
                                                   CsrfTokenRepository csrfTokenRepository, AuthProperties authProperties,
                                                   ObjectProvider<Clock> clock)
            throws Exception {
        SecurityErrorHandler errorHandler = new SecurityErrorHandler();

        http
                // ===== 인증: 서버 세션 (Spring Session JDBC — PostgreSQL) =====
                // 세션은 로그인 API 에서만 만든다(LoginSessionManager.start) — 여기서는 있는 세션을 읽기만 한다
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.NEVER))
                .securityContext(context -> context.securityContextRepository(new HttpSessionSecurityContextRepository()))
                // 로그인 전 요청을 세션에 저장해 두었다가 로그인 후 되돌리는 기능은 쓰지 않는다 (익명 세션이 생기지 않게)
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                // 로그인 후 12시간이 지난 세션 종료 (ISMS A-8) — 로그아웃·권한 판단보다 먼저
                .addFilterBefore(new AbsoluteSessionTimeoutFilter(authProperties.sessionAbsoluteTimeout(),
                        clock.getIfAvailable(Clock::systemUTC)), LogoutFilter.class)
                // 비밀번호 변경이 필요한 사용자는 변경 화면·API 외 차단 (T01-06, ISMS A-6) — 세션 확인 다음
                .addFilterAfter(new PasswordChangeRequiredFilter(errorHandler), AbsoluteSessionTimeoutFilter.class)

                // ===== 접근 규칙 =====
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.svg", "/favicon.ico").permitAll()
                        .requestMatchers(HttpMethod.GET, "/login").permitAll()
                        .requestMatchers(HttpMethod.POST, LOGIN_API).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers("/api/v1/users/me", "/api/v1/users/me/**").authenticated()
                        .requestMatchers("/admin/**", "/api/v1/users", "/api/v1/users/**").hasRole("ADMIN")
                        // 시스템 관리(M09): 감사 로그·접속기록 조회는 관리자만 — 컨트롤러 @PreAuthorize 와 이중 방어 (T08-02·T08-02b)
                        .requestMatchers(SYSTEM_MENU_APIS).hasRole("ADMIN")
                        // 상품 메뉴(M03): 조회는 로그인 사용자, 변경은 ADMIN — 컨트롤러 @PreAuthorize 와 이중 방어 (T03-01)
                        .requestMatchers(HttpMethod.POST, PRODUCT_MENU_APIS).hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, PRODUCT_MENU_APIS).hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, PRODUCT_MENU_APIS).hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, PRODUCT_MENU_APIS).hasRole("ADMIN")
                        // 거래처 메뉴(M04): 비활성·삭제만 ADMIN — @PreAuthorize 만 두면 권한 없는 사용자가 403 대신 400 을 받는다 (S-042, T04-02)
                        .requestMatchers(HttpMethod.PATCH, CUSTOMER_MENU_APIS).hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, CUSTOMER_MENU_APIS).hasRole("ADMIN")
                        // 수금(M08): 삭제(오입력 정정)만 ADMIN — 잘못된 ID 형식에도 400 대신 403 이 먼저 (S-042, T09-01)
                        .requestMatchers(HttpMethod.DELETE, RECEIPT_MENU_APIS).hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))

                // ===== CSRF: 쿠키 저장 (HttpOnly·SameSite=Strict) — 화면은 meta 태그로 토큰 전달 =====
                // 요청마다 토큰을 바꾸지 않는다: (JWT 시절 STATELESS 에서) 기본 설정이 매 요청을 "새 로그인"으로 보고 토큰을 교체했다
                // → 화면을 연 뒤 다른 요청(예: 내 정보·상태 조회)이 오가면 화면의 토큰이 낡아 변경 요청이 403 이 되던 버그 수정.
                //   토큰 고정 공격 방어용 교체는 로그인 성공 시 한 번만 한다 (AuthApiController). (T01-04 버그 수정, 사용자 승인 2026-12-02)
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()))

                // ===== 로그아웃 (화면 폼): 접속기록 → 세션 삭제(Spring Security 기본, 쿠키는 Spring Session 이 만료) → 로그인 화면 =====
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .addLogoutHandler((request, response, authentication) -> {
                            if (authentication != null && authentication.getPrincipal() instanceof LoginUser loginUser) {
                                sessionManager.recordLogout(loginUser, ClientInfo.from(request));
                            }
                        })
                        .invalidateHttpSession(true)
                        .logoutSuccessUrl("/login?logout"))

                // ===== 보안 헤더 (T00-06, ISMS W-5) =====
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy(PERMISSIONS_POLICY)));
        return http.build();
    }

    /**
     * CSRF 토큰 저장소 — 쿠키 XSRF-TOKEN. JS 는 쿠키가 아닌 화면의 meta 태그로 토큰을 받으므로 HttpOnly 로 둔다.
     * 로그인 성공 시 토큰을 교체하려고 빈으로 등록한다 (AuthApiController).
     * 세션 저장소를 쓰지 않는 이유: 로그인 전 화면(로그인 폼)에도 토큰이 필요한데, 세션에 두면 방문자마다 세션이 생긴다.
     */
    @Bean
    public CsrfTokenRepository csrfTokenRepository(AuthProperties authProperties) {
        CookieCsrfTokenRepository repository = new CookieCsrfTokenRepository();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie
                .httpOnly(true)
                .sameSite("Strict")
                .secure(authProperties.cookieSecure()));
        return repository;
    }
}
