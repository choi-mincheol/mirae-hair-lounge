package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.jwt.AccessTokenClaims;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.Instant;
import java.util.List;

/**
 * 로그인한 사용자 — 인증된 요청의 주체(principal). (T01-04)
 *
 * <p>Access Token 의 클레임으로 만든다. 매 요청 DB 를 조회하지 않기 위해 화면·권한 판단에 필요한 값만 담는다.
 * 컨트롤러에서는 {@code @AuthenticationPrincipal LoginUser loginUser} 로 받아 쓴다.</p>
 *
 * <p>{@link #getName()} 은 사용자 이름을 돌려준다 → Thymeleaf {@code sec:authentication="name"}(상단 바)에 표시된다.</p>
 *
 * @param userId    사용자 ID
 * @param userName  사용자 이름
 * @param role      역할 → 권한 {@code ROLE_ADMIN} / {@code ROLE_USER}
 * @param sessionId 로그인 세션 ID (Redis)
 * @param tokenId   Access Token ID (jti) — 로그아웃 블랙리스트용 (T01-05)
 * @param expiresAt Access Token 만료 시각
 * @param mustChangePassword 비밀번호 변경 필요 — true 면 비밀번호 변경 외 기능 차단 (T01-06, ISMS A-6)
 */
public record LoginUser(long userId, String userName, UserRole role, String sessionId, String tokenId, Instant expiresAt,
                        boolean mustChangePassword)
        implements AuthenticatedPrincipal {

    /** 비밀번호 변경 필요 없음(false)으로 만든다 — 테스트 등 호환용 */
    public LoginUser(long userId, String userName, UserRole role, String sessionId, String tokenId, Instant expiresAt) {
        this(userId, userName, role, sessionId, tokenId, expiresAt, false);
    }

    /** 검증된 Access Token 클레임으로 만든다 */
    public static LoginUser from(AccessTokenClaims claims) {
        return new LoginUser(claims.userId(), claims.userName(), claims.role(), claims.sessionId(), claims.tokenId(),
                claims.expiresAt(), claims.mustChangePassword());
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
