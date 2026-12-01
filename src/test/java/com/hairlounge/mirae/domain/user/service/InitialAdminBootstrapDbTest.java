package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.security.PasswordPolicy;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link InitialAdminBootstrap} + 실제 DB 테스트. (T01-07 — embedded PostgreSQL, 각 테스트는 끝나면 롤백)
 *
 * <p>같은 테스트 DB 를 쓰는 다른 테스트가 관리자를 만들어 두었을 수 있으므로, 테스트 시작 시 (롤백될 트랜잭션 안에서)
 * 관리자를 지워 "관리자 0명" 상태를 만든다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class InitialAdminBootstrapDbTest {

    /** 테스트용 가짜 비밀번호 (규칙 충족) */
    private static final String PASSWORD = "Init#Admin2026";

    private final PasswordEncoder passwordEncoder = new SecurityConfig().passwordEncoder();

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void noAdmins() {
        jdbc.update("DELETE FROM password_history WHERE user_id IN (SELECT user_id FROM app_user WHERE role = 'ADMIN')");
        jdbc.update("DELETE FROM app_user WHERE role = 'ADMIN'");
    }

    @Test
    @DisplayName("관리자가 없으면 1번만 만들고, 다시 실행해도(재기동) 더 만들지 않는다")
    void createsOnlyOnce() {
        InitialAdminBootstrap bootstrap = bootstrap("initadmin");

        assertThat(bootstrap.bootstrap()).as("첫 기동").isTrue();
        assertThat(bootstrap.bootstrap()).as("재기동").isFalse();

        assertThat(userMapper.countByRole(UserRole.ADMIN)).isEqualTo(1L);
    }

    @Test
    @DisplayName("만들어진 관리자: ADMIN·ACTIVE, 비밀번호는 BCrypt(12) 해시로 저장되어 원래 비밀번호와 일치, 첫 로그인 때 변경 강제")
    void createdAdminIsStoredSafely() {
        bootstrap("initadmin").bootstrap();

        AppUser admin = userMapper.findByLoginId("initadmin").orElseThrow();
        assertThat(admin.role()).isEqualTo(UserRole.ADMIN);
        assertThat(admin.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.mustChangePassword()).isTrue();
        assertThat(admin.passwordChangedAt()).isNotNull();
        assertThat(admin.passwordHash()).startsWith("{bcrypt}$2a$12$").doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, admin.passwordHash())).isTrue();
    }

    @Test
    @DisplayName("관리자 수는 상태와 관계없이 센다 — 비활성 관리자만 있어도 새로 만들지 않는다")
    void disabledAdminStillCounts() {
        bootstrap("initadmin").bootstrap();
        jdbc.update("UPDATE app_user SET status = 'DISABLED' WHERE login_id = 'initadmin'");

        assertThat(bootstrap("otheradmin").bootstrap()).isFalse();
        assertThat(userMapper.findByLoginId("otheradmin")).isEmpty();
    }

    private InitialAdminBootstrap bootstrap(String loginId) {
        return new InitialAdminBootstrap(userMapper, passwordEncoder, new PasswordPolicy(),
                new InitialAdminProperties(loginId, PASSWORD, "최대표"), Clock.systemUTC());
    }
}
