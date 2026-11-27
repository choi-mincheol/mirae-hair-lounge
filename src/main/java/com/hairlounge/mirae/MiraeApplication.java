package com.hairlounge.mirae;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 미래미용마트 ERP 애플리케이션 시작점.
 *
 * <p>하나의 Spring Boot 애플리케이션이 Thymeleaf 화면과 REST API(/api/v1/**)를 함께 제공한다.
 * (별도 프론트 서버 없음 — docs/02-architecture.md 1장)</p>
 *
 * <p>패키지 구조</p>
 * <ul>
 *   <li>{@code com.hairlounge.mirae.global} : 설정, 보안, 오류 처리 등 도메인 공통</li>
 *   <li>{@code com.hairlounge.mirae.domain.*} : 도메인별(상품, 거래처, 판매, 재고 ...) 기능</li>
 * </ul>
 *
 * <p>실행 프로파일: 지정하지 않으면 {@code local}(개발용)이 적용되고,
 * 개인 PC 운영 시에는 {@code --spring.profiles.active=prod} 로 실행한다.</p>
 */
@SpringBootApplication
public class MiraeApplication {

    /**
     * 애플리케이션을 기동한다.
     *
     * @param args 실행 인자 (예: --spring.profiles.active=prod)
     */
    public static void main(String[] args) {
        SpringApplication.run(MiraeApplication.class, args);
    }
}
