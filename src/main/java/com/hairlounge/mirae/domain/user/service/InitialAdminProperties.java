package com.hairlounge.mirae.domain.user.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 초기 관리자 계정 설정 ({@code mirae.init-admin.*}). (T01-07, 설계: docs/02-architecture.md 4.6, ISMS A-11)
 *
 * <p>값은 저장소 밖 {@code ~/.mirae/mirae.env} 의 환경변수로만 받는다. (코드·SQL 에 기본 계정·비밀번호 없음)</p>
 * <ul>
 *   <li>{@code MIRAE_INIT_ADMIN_LOGIN_ID} — 관리자 아이디 (영문 소문자·숫자 4~20자)</li>
 *   <li>{@code MIRAE_INIT_ADMIN_PASSWORD} — 임시 비밀번호 (비밀번호 규칙 충족, 첫 로그인 때 변경 강제)</li>
 *   <li>{@code MIRAE_INIT_ADMIN_NAME} — 표시 이름 (생략 시 "관리자")</li>
 * </ul>
 * 관리자가 한 명도 없을 때만 쓰이며, 계정을 만든 뒤에는 mirae.env 에서 지워야 한다.
 *
 * <p><b>보안:</b> {@link #toString()} 은 비밀번호를 가린다.</p>
 */
@ConfigurationProperties("mirae.init-admin")
public record InitialAdminProperties(String loginId, String password, String name) {

    /** 아이디·비밀번호 중 하나라도 설정되어 있는지 */
    public boolean isConfigured() {
        return hasText(loginId) || hasText(password);
    }

    static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "InitialAdminProperties[loginId=" + loginId + ", password=[PROTECTED], name=" + name + "]";
    }
}
