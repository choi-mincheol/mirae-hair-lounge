package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 로그인한 사용자 — 인증된 요청의 주체(principal). (T01-04, T11-01 세션 로그인으로 전환)
 *
 * <p>로그인 성공 시 만들어 <b>로그인 세션(spring_session, PostgreSQL)</b> 의 보안 컨텍스트에 저장한다
 * ({@code LoginSessionManager}). 매 요청 DB 의 사용자 테이블을 조회하지 않기 위해 화면·권한 판단에 필요한 값만 담는다.
 * 컨트롤러에서는 {@code @AuthenticationPrincipal LoginUser loginUser} 로 받아 쓴다.</p>
 *
 * <p><b>세션에 저장되므로</b> 직렬화할 수 있어야 한다({@link Serializable}). 비밀번호·해시 같은 비밀 값은 절대 넣지 않는다
 * (세션 속성은 DB 에 저장된다 — ISMS L-4). 필드를 바꾸면 이미 저장된 세션은 읽지 못해 그 사용자는 다시 로그인한다.</p>
 *
 * <p>{@link #getName()} 은 사용자 이름을 돌려준다 → Thymeleaf {@code sec:authentication="name"}(상단 바)에 표시된다.
 * 사용자별 세션 검색에는 이름(중복 가능)이 아니라 사용자 ID 를 쓴다 ({@code LoginSessionManager#principalName}).</p>
 *
 * @param userId             사용자 ID
 * @param userName           사용자 이름
 * @param role               역할 → 권한 {@code ROLE_ADMIN} / {@code ROLE_USER}
 * @param mustChangePassword 비밀번호 변경 필요 — true 면 비밀번호 변경 외 기능 차단 (T01-06, ISMS A-6)
 */
public record LoginUser(long userId, String userName, UserRole role, boolean mustChangePassword)
        implements AuthenticatedPrincipal, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 비밀번호 변경 필요 없음(false)으로 만든다 */
    public LoginUser(long userId, String userName, UserRole role) {
        this(userId, userName, role, false);
    }

    /** 비밀번호를 바꾼 뒤의 사용자 — "비밀번호 변경 필요" 표시만 내린다 (현재 세션 갱신용) */
    public LoginUser passwordChanged() {
        return new LoginUser(userId, userName, role, false);
    }

    /** Spring Security 권한 (ROLE_ 접두어 — {@code hasRole('ADMIN')} 규칙과 짝) */
    public List<GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    /** 화면 표시용 이름 */
    @Override
    public String getName() {
        return userName;
    }
}
