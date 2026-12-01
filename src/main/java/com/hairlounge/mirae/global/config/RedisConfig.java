package com.hairlounge.mirae.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

/**
 * Redis 설정. (T00-05, 설계: docs/09-redis-guide.md 5장)
 *
 * <p><b>접속 정보</b>(호스트·포트·비밀번호·타임아웃)는 application*.yml 의 {@code spring.data.redis.*} 로 지정하고,
 * 연결 객체({@link RedisConnectionFactory})와 {@code StringRedisTemplate} 은 Spring Boot 자동 설정을 그대로 쓴다.</p>
 *
 * <p><b>이 클래스가 하는 일:</b> Spring Boot 가 기본으로 만드는 {@code redisTemplate} 빈을 교체한다.
 * 기본 {@code redisTemplate} 은 값을 <b>Java 직렬화</b>(JdkSerializationRedisSerializer)로 저장·복원하는데,
 * Redis 에 들어간 값이 조작되면 복원(역직렬화) 과정에서 임의 코드가 실행될 수 있는 취약점 유형이 있다.
 * 또 redis-cli 로 봤을 때 사람이 읽을 수 없는 바이트로 저장된다.
 * → 키·값·Hash 를 모두 <b>문자열</b>로 저장하도록 바꿔, 실수로 이 빈을 주입받아도 Java 직렬화가 쓰이지 않게 한다.</p>
 *
 * <p><b>코드 작성 규칙:</b> Redis 를 다루는 코드는 {@code StringRedisTemplate} 을 주입받아 쓴다.
 * 객체를 저장해야 하면 Hash 필드(문자열)로 나눠 저장한다. (docs/09-redis-guide.md 5.3)</p>
 */
@Configuration(proxyBeanMethods = false)
public class RedisConfig {

    /**
     * 문자열 전용 {@code redisTemplate}.
     *
     * <p>빈 이름이 {@code redisTemplate} 이어야 Spring Boot 기본 빈(같은 이름일 때만 생성)이 만들어지지 않는다.</p>
     */
    @Bean
    public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        RedisSerializer<String> string = RedisSerializer.string();
        template.setKeySerializer(string);
        template.setValueSerializer(string);
        template.setHashKeySerializer(string);
        template.setHashValueSerializer(string);
        // 위에서 지정하지 않은 경우에 쓰이는 기본 직렬화도 문자열로 고정 (Java 직렬화가 끼어들 여지 제거)
        template.setDefaultSerializer(string);
        template.setEnableDefaultSerializer(true);
        return template;
    }
}
