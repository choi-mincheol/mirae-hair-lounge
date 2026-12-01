package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.domain.auth.service.AuthProperties;
import com.hairlounge.mirae.domain.user.service.InitialAdminProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 계정·인증 관련 설정 활성화.
 * <ul>
 *   <li>{@code mirae.auth.*} — 로그인·세션 정책 (T01-03)</li>
 *   <li>{@code mirae.init-admin.*} — 초기 관리자 계정 (T01-07)</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AuthProperties.class, InitialAdminProperties.class})
public class AuthConfig {
}
