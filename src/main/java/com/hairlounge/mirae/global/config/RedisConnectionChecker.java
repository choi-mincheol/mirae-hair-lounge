package com.hairlounge.mirae.global.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

/**
 * 앱 기동 직후 Redis 연결을 한 번 확인하고 결과를 로그로 알려주는 컴포넌트. (T00-05)
 *
 * <p><b>왜 필요한가:</b> Redis 접속은 처음 사용할 때 이루어지므로(지연 연결), Redis 가 꺼져 있거나 비밀번호가 틀려도
 * 앱은 정상 기동된 것처럼 보인다. 나중에 로그인할 때서야 오류가 나면 원인을 찾기 어려우므로,
 * 기동 시점에 미리 확인해 <b>무엇을 하면 되는지</b>까지 알려준다.</p>
 *
 * <p><b>실패해도 기동을 막지 않는다:</b> Redis 를 쓰는 기능(로그인 세션)은 T01 에서 생긴다. 그 전까지 Redis 없이도
 * 다른 화면 개발을 할 수 있게 경고만 남긴다. 인증 단계에서 Redis 가 없으면 요청을 거부하는 처리(fail-closed)는
 * T01-04/05 에서 구현한다. (docs/09-redis-guide.md 4.6)</p>
 *
 * <p>운영 상태 점검은 {@code /actuator/health} 의 Redis 항목으로도 확인할 수 있다. (Redis 가 내려가면 DOWN)</p>
 */
@Component
public class RedisConnectionChecker implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RedisConnectionChecker.class);

    private final RedisConnectionFactory connectionFactory;

    public RedisConnectionChecker(RedisConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    /** 기동이 끝나면 PING 을 보내 연결을 확인한다. */
    @Override
    public void run(ApplicationArguments args) {
        check();
    }

    /**
     * Redis 에 PING 을 보내 연결 가능 여부를 확인하고 로그를 남긴다.
     *
     * @return 연결 성공 여부 (테스트에서 결과를 확인하기 위해 반환)
     */
    boolean check() {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            String reply = connection.ping();
            log.info("Redis 연결 확인 완료 (PING → {})", reply);
            return true;
        } catch (RuntimeException e) {
            // 예외 메시지에는 접속 주소 정도만 들어 있고 비밀번호는 포함되지 않는다. 원인 구분을 위해 예외 종류와 메시지를 남긴다.
            log.warn("""
                    Redis 에 연결할 수 없습니다. 로그인 등 Redis 를 쓰는 기능이 동작하지 않습니다. (원인: {}: {})
                      1) Redis 실행 여부 확인
                         - macOS: brew services list  → 꺼져 있으면 brew services start redis
                         - Windows: 설치한 방식대로 Redis 를 켠다 (WSL2 Ubuntu: sudo service redis-server start / Memurai: 서비스 시작) — docs/10-dev-environment.md
                      2) 비밀번호 확인: ~/.mirae/mirae.env 의 MIRAE_REDIS_PASSWORD 가 Redis 설정(redis.conf)의 requirepass 와 같은지
                      3) 자세한 설명: docs/09-redis-guide.md""",
                    e.getClass().getSimpleName(), rootMessage(e));
            return false;
        }
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getMessage();
    }
}
