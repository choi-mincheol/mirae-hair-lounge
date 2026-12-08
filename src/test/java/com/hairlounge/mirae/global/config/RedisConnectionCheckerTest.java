package com.hairlounge.mirae.global.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * {@link RedisConnectionChecker} 단위 테스트. (T00-05)
 *
 * <p>Redis 서버 없이 Mock 으로 성공·실패 상황을 만들어, 로그 안내와 "실패해도 기동을 막지 않는다"는 규칙을 검증한다.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
class RedisConnectionCheckerTest {

    private final RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
    private final RedisConnectionChecker checker = new RedisConnectionChecker(connectionFactory);

    @Test
    @DisplayName("Redis 가 응답하면 연결 확인 완료 로그를 남기고, 사용한 연결을 닫는다")
    void logsSuccessAndClosesConnection(CapturedOutput output) {
        RedisConnection connection = mock(RedisConnection.class);
        given(connectionFactory.getConnection()).willReturn(connection);
        given(connection.ping()).willReturn("PONG");

        assertThat(checker.check()).isTrue();

        assertThat(output).contains("Redis 연결 확인 완료 (PING → PONG)");
        verify(connection).close();
    }

    @Test
    @DisplayName("Redis 에 연결할 수 없으면 해결 방법을 담은 경고를 남기고, 예외를 던지지 않는다 (기동 계속)")
    void logsGuidanceWithoutThrowingWhenUnavailable(CapturedOutput output) {
        given(connectionFactory.getConnection())
                .willThrow(new RedisConnectionFailureException("Unable to connect to 127.0.0.1:6379"));

        // ApplicationRunner 로 실행되는 경로 그대로 호출해도 예외가 밖으로 나가지 않아야 앱 기동이 계속된다
        assertThatCode(() -> checker.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        assertThat(checker.check()).isFalse();

        assertThat(output)
                .contains("Redis 에 연결할 수 없습니다")
                .contains("brew services start redis")          // macOS
                .contains("docs/10-dev-environment.md")         // Windows (WSL2·Memurai 안내 문서)
                .contains("~/.mirae/mirae.env")
                .contains("RedisConnectionFailureException");
    }
}
