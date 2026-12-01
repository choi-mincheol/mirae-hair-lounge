package com.hairlounge.mirae.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 현재 시각 제공자. (T01-03)
 *
 * <p>잠금 해제 시각·토큰 만료처럼 "지금"이 중요한 로직은 {@code Instant.now()} 대신 이 {@link Clock} 을 주입받는다.
 * 테스트에서 고정 시계를 넣어 "30분 뒤"를 기다리지 않고 검증하기 위함이다.
 * DB 는 UTC 로 저장하므로 UTC 시계를 쓴다. (화면 표시는 Asia/Seoul 로 변환)</p>
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
