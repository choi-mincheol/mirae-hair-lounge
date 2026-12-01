package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.global.security.jwt.JwtProperties;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * JWT 설정. (T01-02)
 *
 * <p>{@link JwtProperties}({@code mirae.jwt.*})를 읽어 {@link JwtProvider} 를 등록한다.
 * 시크릿이 없거나 약하면 {@code JwtProperties} 생성 단계에서 예외가 나 <b>앱 기동이 중단</b>된다. (ISMS C-3)</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    /** Access Token 발급·검증기 — 운영 시각은 시스템 시계(UTC) */
    @Bean
    public JwtProvider jwtProvider(JwtProperties properties) {
        return new JwtProvider(properties, Clock.systemUTC());
    }
}
