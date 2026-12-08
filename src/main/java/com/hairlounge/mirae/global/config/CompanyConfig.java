package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.domain.sales.service.CompanyProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 회사(공급자) 정보 설정 활성화 — {@code mirae.company.*} (T06-05, 거래명세서 공급자 칸).
 * 값은 저장소 밖 {@code ~/.mirae/mirae.env} 에 적는다 ({@link CompanyProperties} 참고).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CompanyProperties.class)
public class CompanyConfig {
}
