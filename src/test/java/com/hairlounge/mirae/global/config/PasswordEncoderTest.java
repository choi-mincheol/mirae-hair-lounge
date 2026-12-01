package com.hairlounge.mirae.global.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 비밀번호 암호화기({@link SecurityConfig#passwordEncoder()}) 테스트. (T01-01, ISMS A-3)
 */
class PasswordEncoderTest {

    private final PasswordEncoder encoder = new SecurityConfig().passwordEncoder();

    @Test
    @DisplayName("저장 형식은 {bcrypt}$2a$12$... 이다 (BCrypt, 강도 12, 방식 식별자 포함)")
    void hashFormat() {
        String hash = encoder.encode("Mirae#2026Erp");

        assertThat(hash).startsWith("{bcrypt}$2a$12$");
        // DB 컬럼 VARCHAR(100) 안에 들어가야 한다 ({bcrypt} 8자 + BCrypt 60자)
        assertThat(hash).hasSize(68);
        assertThat(hash).doesNotContain("Mirae#2026Erp");
    }

    @Test
    @DisplayName("같은 비밀번호도 매번 다른 해시가 만들어지고(무작위 salt), 둘 다 원래 비밀번호와 일치한다")
    void saltedAndMatches() {
        String first = encoder.encode("Mirae#2026Erp");
        String second = encoder.encode("Mirae#2026Erp");

        assertThat(first).isNotEqualTo(second);
        assertThat(encoder.matches("Mirae#2026Erp", first)).isTrue();
        assertThat(encoder.matches("Mirae#2026Erp", second)).isTrue();
        assertThat(encoder.matches("mirae#2026erp", first)).as("대소문자가 다르면 불일치").isFalse();
    }

    @Test
    @DisplayName("평문({noop})이나 방식 식별자가 없는 값은 비밀번호로 인정하지 않는다 (DB 에 평문이 들어가도 로그인 불가)")
    void plainTextIsNeverAccepted() {
        assertThatThrownBy(() -> encoder.matches("plain-text-pw", "{noop}plain-text-pw")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> encoder.matches("plain-text-pw", "plain-text-pw")).isInstanceOf(IllegalArgumentException.class);
    }
}
