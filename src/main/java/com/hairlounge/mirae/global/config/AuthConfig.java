package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.domain.auth.service.AuthProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 로그인·세션 정책 설정({@code mirae.auth.*}) 활성화. (T01-03)
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
public class AuthConfig {
}
