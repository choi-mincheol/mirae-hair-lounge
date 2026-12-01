package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.security.PasswordPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link InitialAdminBootstrap} 단위 테스트. (T01-07 — 경우별 동작, 로그·오류 메시지에 비밀번호 미노출)
 */
@ExtendWith(OutputCaptureExtension.class)
class InitialAdminBootstrapTest {

    private static final Instant NOW = Instant.parse("2026-12-01T01:00:00Z");
    /** 테스트용 가짜 비밀번호 (규칙 충족, 테스트 아이디 admin·staff01 을 포함하지 않음) */
    private static final String VALID_PASSWORD = "Mirae#Start2026";

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

    private InitialAdminBootstrap bootstrap(String loginId, String password, String name) {
        given(passwordEncoder.encode(anyString())).willReturn("{bcrypt}encoded");
        return new InitialAdminBootstrap(userMapper, passwordEncoder, new PasswordPolicy(),
                new InitialAdminProperties(loginId, password, name), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("관리자가 없고 설정이 올바르면 ADMIN 을 만든다 — BCrypt 해시, 첫 로그인 때 비밀번호 변경 강제, 비밀번호는 로그에 없음")
    void createsAdminWhenNoneExists(CapturedOutput output) {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);

        boolean created = bootstrap("admin", VALID_PASSWORD, "최대표").bootstrap();

        assertThat(created).isTrue();
        ArgumentCaptor<UserInsertParam> param = ArgumentCaptor.forClass(UserInsertParam.class);
        verify(userMapper).insert(param.capture());
        assertThat(param.getValue().getLoginId()).isEqualTo("admin");
        assertThat(param.getValue().getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(param.getValue().getPasswordHash()).isEqualTo("{bcrypt}encoded");
        assertThat(param.getValue().isMustChangePassword()).isTrue();
        assertThat(param.getValue().getUserName()).isEqualTo("최대표");
        assertThat(param.getValue().getPasswordChangedAt()).isEqualTo(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(passwordEncoder).encode(VALID_PASSWORD);

        assertThat(output).contains("초기 관리자 계정을 만들었습니다: loginId=admin")
                .contains("MIRAE_INIT_ADMIN_PASSWORD 줄을 지우세요")
                .doesNotContain(VALID_PASSWORD);
    }

    @Test
    @DisplayName("이름을 비워 두면 '관리자'로, 아이디 앞뒤 공백은 제거해 만든다")
    void defaultNameAndTrimmedLoginId() {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);

        bootstrap("  admin  ", VALID_PASSWORD, " ").bootstrap();

        ArgumentCaptor<UserInsertParam> param = ArgumentCaptor.forClass(UserInsertParam.class);
        verify(userMapper).insert(param.capture());
        assertThat(param.getValue().getLoginId()).isEqualTo("admin");
        assertThat(param.getValue().getUserName()).isEqualTo("관리자");
    }

    @Test
    @DisplayName("관리자가 이미 있으면 아무것도 만들지 않는다 (평상시, 경고 없음)")
    void skipsWhenAdminExists(CapturedOutput output) {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(1L);

        assertThat(bootstrap("", "", "관리자").bootstrap()).isFalse();

        verify(userMapper, never()).insert(any());
        assertThat(output).doesNotContain("관리자 계정이 없습니다").doesNotContain("지우세요");
    }

    @Test
    @DisplayName("관리자가 이미 있는데 설정이 남아 있으면 만들지 않고 'mirae.env 에서 지우세요' 경고를 남긴다")
    void warnsToRemoveSettingsWhenAdminExists(CapturedOutput output) {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(1L);

        assertThat(bootstrap("admin", VALID_PASSWORD, "관리자").bootstrap()).isFalse();

        verify(userMapper, never()).insert(any());
        assertThat(output).contains("관리자 계정이 이미 있어").contains("줄을 지우세요").doesNotContain(VALID_PASSWORD);
    }

    @Test
    @DisplayName("관리자도 없고 설정도 없으면 만들지 않고 설정 방법을 안내한다 (앱은 계속 기동)")
    void warnsWhenNoAdminAndNoSettings(CapturedOutput output) {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);

        assertThat(bootstrap("", "", "관리자").bootstrap()).isFalse();

        verify(userMapper, never()).insert(any());
        assertThat(output).contains("관리자 계정이 없습니다").contains("MIRAE_INIT_ADMIN_LOGIN_ID");
    }

    @Test
    @DisplayName("아이디 형식이 틀리면(대문자) 기동을 중단한다")
    void invalidLoginIdStopsStartup() {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);

        assertThatThrownBy(() -> bootstrap("Admin", VALID_PASSWORD, "관리자").bootstrap())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("영문 소문자·숫자 4~20자");
        verify(userMapper, never()).insert(any());
    }

    @Test
    @DisplayName("비밀번호가 규칙에 맞지 않으면 기동을 중단하고 위반 항목을 알려 준다 (비밀번호는 메시지에 없음)")
    void weakPasswordStopsStartup() {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);
        String weak = "abcd1234";

        assertThatThrownBy(() -> bootstrap("admin", weak, "관리자").bootstrap())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("비밀번호 규칙에 맞지 않습니다")
                .hasMessageContaining("10자 이상")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(weak));
        verify(userMapper, never()).insert(any());
    }

    @Test
    @DisplayName("비밀번호에 아이디가 들어 있으면 기동을 중단한다")
    void passwordContainingLoginIdStopsStartup() {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);

        assertThatThrownBy(() -> bootstrap("admin", "Admin#2026x", "관리자").bootstrap())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("아이디를 포함할 수 없습니다");
    }

    @Test
    @DisplayName("같은 아이디의 일반 사용자가 이미 있으면 다른 아이디를 쓰라고 안내하며 기동을 중단한다")
    void duplicateLoginIdStopsStartupWithGuidance() {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);
        given(userMapper.insert(any())).willThrow(new DuplicateKeyException("uk_app_user_login_id"));

        assertThatThrownBy(() -> bootstrap("staff01", VALID_PASSWORD, "관리자").bootstrap())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("이미 일반 사용자가 쓰고 있습니다");
    }

    @Test
    @DisplayName("이름이 50자를 넘으면 기동을 중단한다")
    void tooLongNameStopsStartup() {
        given(userMapper.countByRole(UserRole.ADMIN)).willReturn(0L);

        assertThatThrownBy(() -> bootstrap("admin", VALID_PASSWORD, "가".repeat(51)).bootstrap())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("50자 이하");
    }

    @Test
    @DisplayName("설정 객체를 문자열로 출력해도 비밀번호는 보이지 않는다")
    void propertiesToStringHidesPassword() {
        assertThat(new InitialAdminProperties("admin", VALID_PASSWORD, "관리자").toString())
                .doesNotContain(VALID_PASSWORD).contains("[PROTECTED]");
    }
}
