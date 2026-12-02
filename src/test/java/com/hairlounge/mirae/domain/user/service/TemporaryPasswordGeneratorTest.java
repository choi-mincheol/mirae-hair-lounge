package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.global.security.PasswordPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link TemporaryPasswordGenerator} 테스트. (T02-02)
 */
class TemporaryPasswordGeneratorTest {

    private final PasswordPolicy policy = new PasswordPolicy();
    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator(policy);

    @Test
    @DisplayName("2000번 만들어도 모두 12자, 대문자·소문자·숫자·특수문자 포함, 비밀번호 규칙 통과, 헷갈리는 글자(0 O 1 l I) 없음, 중복 없음")
    void alwaysValid() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String pw = generator.generate("staff01");
            assertThat(pw).hasSize(TemporaryPasswordGenerator.LENGTH)
                    .containsPattern("[A-Z]").containsPattern("[a-z]").containsPattern("[0-9]").containsPattern("[!@#$%^&*\\-_+=]")
                    .doesNotContain("0", "O", "1", "l", "I");
            assertThat(policy.isValid(pw, "staff01")).isTrue();
            seen.add(pw);
        }
        assertThat(seen).hasSize(2000);
    }

    @Test
    @DisplayName("규칙에 걸리는 후보(아이디 포함 등)는 버리고 다시 만든다 — 짧은 아이디로 많이 만들어도 아이디가 들어가지 않음")
    void retriesWhenPolicyFails() {
        TemporaryPasswordGenerator seeded = new TemporaryPasswordGenerator(policy, new Random(42));
        for (int i = 0; i < 2000; i++) {
            String pw = seeded.generate("abcd");
            assertThat(pw.toLowerCase()).doesNotContain("abcd");
            assertThat(policy.isValid(pw, "abcd")).isTrue();
        }
    }
}
