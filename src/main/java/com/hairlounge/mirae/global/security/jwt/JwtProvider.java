package com.hairlounge.mirae.global.security.jwt;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static com.hairlounge.mirae.global.security.jwt.TokenValidationException.Reason.EXPIRED;
import static com.hairlounge.mirae.global.security.jwt.TokenValidationException.Reason.INVALID;

/**
 * Access Token(JWT) 발급·검증기. (T01-02, 설계: docs/02-architecture.md 4.2 — ISMS C-3, W-4)
 *
 * <p><b>토큰 형식</b>: HS256 서명 JWT, 유효시간 15분({@code mirae.jwt.access-token-ttl})</p>
 * <table>
 *   <caption>클레임</caption>
 *   <tr><th>클레임</th><th>값</th></tr>
 *   <tr><td>{@code iss}</td><td>발급자 ({@code mirae-erp})</td></tr>
 *   <tr><td>{@code sub}</td><td>사용자 ID</td></tr>
 *   <tr><td>{@code role}</td><td>역할 (ADMIN / USER)</td></tr>
 *   <tr><td>{@code name}</td><td>사용자 이름 — 화면 상단 표시용 (T01-04 추가, 매 요청 DB 조회를 피하기 위함)</td></tr>
 *   <tr><td>{@code sid}</td><td>로그인 세션 ID — Redis 세션과 연결 (유휴 타임아웃·강제 로그아웃, T01-05)</td></tr>
 *   <tr><td>{@code jti}</td><td>토큰 고유 ID — 로그아웃 블랙리스트 키 (T01-05)</td></tr>
 *   <tr><td>{@code iat} / {@code exp}</td><td>발급 / 만료 시각</td></tr>
 * </table>
 *
 * <p><b>검증 규칙</b> ({@link #parse})</p>
 * <ol>
 *   <li>서명: 우리 시크릿으로 만든 <b>HS256</b> 서명만 인정. {@code alg: none}(서명 없음)·다른 알고리즘은 거부 → 토큰 위조 차단</li>
 *   <li>발급자: {@code iss} 가 설정값과 같아야 함</li>
 *   <li>만료: {@code exp} 가 지났으면 {@link TokenValidationException.Reason#EXPIRED} (다른 실패와 구분 — 재발급 판단용)</li>
 *   <li>필수 클레임: sub(숫자)·role(정해진 값)·sid·name·jti·iat 가 모두 있어야 함</li>
 * </ol>
 * 만료는 라이브러리 기본 검증 대신 여기서 직접 확인한다. 그래야 "만료"와 "위조"를 문구 해석 없이 확실히 구분할 수 있다.
 *
 * <p><b>보안:</b> 토큰 원문과 시크릿은 로그·예외 메시지에 남기지 않는다. (ISMS L-4)</p>
 *
 * <p>쿠키로 내려주기·인증 필터 적용은 T01-03~05 에서 한다. 빈 등록은 {@code global/config/JwtConfig}.</p>
 */
public class JwtProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtProvider.class);

    /** 역할 클레임 이름 */
    static final String CLAIM_ROLE = "role";
    /** 세션 ID 클레임 이름 */
    static final String CLAIM_SESSION_ID = "sid";
    /** 사용자 이름 클레임 이름 (T01-04) */
    static final String CLAIM_NAME = "name";
    /** 비밀번호 변경 필요 클레임 이름 (T01-06) — 없으면 false 로 본다 */
    static final String CLAIM_PASSWORD_CHANGE = "pwc";

    private final JwtProperties properties;
    private final Clock clock;
    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;

    /**
     * @param properties JWT 설정 (시크릿은 생성 시점에 이미 검증됨)
     * @param clock      현재 시각 — 운영은 시스템 시계, 테스트는 고정 시계를 넣어 만료를 기다리지 않고 검증한다
     */
    public JwtProvider(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        SecretKey key = properties.secretKey();
        this.encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        // macAlgorithm(HS256): 이 알고리즘으로 서명된 토큰만 받는다 (none·HS512 등 거부)
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        // 기본 검증기(만료 포함)를 발급자 검증으로 교체 — 만료는 parse() 에서 직접 확인해 EXPIRED 로 구분한다
        this.decoder.setJwtValidator(new JwtIssuerValidator(properties.issuer()));
    }

    /**
     * Access Token 을 발급한다.
     *
     * @param userId    사용자 ID
     * @param role      역할
     * @param sessionId 로그인 세션 ID (Redis 세션 키, T01-05)
     * @param userName  사용자 이름 (화면 표시용)
     * @return 서명된 JWT 문자열
     * @throws IllegalArgumentException 인자가 비어 있을 때 (프로그래밍 오류)
     */
    public String createAccessToken(long userId, UserRole role, String sessionId, String userName) {
        return createAccessToken(userId, role, sessionId, userName, false);
    }

    /**
     * Access Token 을 발급한다. (T01-06 — 비밀번호 변경 필요 여부 포함)
     *
     * @param mustChangePassword true 면 비밀번호 변경 전까지 다른 기능 사용 불가 (PasswordChangeRequiredFilter)
     */
    public String createAccessToken(long userId, UserRole role, String sessionId, String userName, boolean mustChangePassword) {
        if (role == null || sessionId == null || sessionId.isBlank() || userName == null || userName.isBlank()) {
            throw new IllegalArgumentException("역할·세션 ID·사용자 이름은 필수입니다.");
        }
        // JWT 시각은 초 단위로 저장되므로 미리 초 단위로 자른다 (발급·검증 값 일치)
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(userId))
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim(CLAIM_ROLE, role.name())
                .claim(CLAIM_SESSION_ID, sessionId)
                .claim(CLAIM_NAME, userName)
                .claim(CLAIM_PASSWORD_CHANGE, mustChangePassword)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * Access Token 을 검증하고 내용을 돌려준다.
     *
     * @param token JWT 문자열 (쿠키 값)
     * @return 검증된 클레임
     * @throws TokenValidationException 만료({@code EXPIRED}) 또는 신뢰할 수 없는 토큰({@code INVALID})
     */
    public AccessTokenClaims parse(String token) {
        if (token == null || token.isBlank()) {
            throw new TokenValidationException(INVALID, "토큰이 비어 있습니다.");
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(token);
        } catch (JwtException e) {
            // 서명 불일치·형식 오류·알고리즘 불일치·발급자 불일치. 원인 종류만 남기고 토큰은 남기지 않는다
            log.debug("Access Token 검증 실패: {}", e.getClass().getSimpleName());
            throw new TokenValidationException(INVALID, "유효하지 않은 토큰입니다.", e);
        }

        Instant expiresAt = jwt.getExpiresAt();
        Instant issuedAt = jwt.getIssuedAt();
        if (expiresAt == null || issuedAt == null) {
            throw new TokenValidationException(INVALID, "토큰에 발급·만료 시각이 없습니다.");
        }
        if (!clock.instant().isBefore(expiresAt)) {
            throw new TokenValidationException(EXPIRED, "만료된 토큰입니다.");
        }
        return new AccessTokenClaims(
                parseUserId(jwt.getSubject()),
                parseRole(jwt.getClaimAsString(CLAIM_ROLE)),
                requireText(jwt.getClaimAsString(CLAIM_SESSION_ID), CLAIM_SESSION_ID),
                requireText(jwt.getClaimAsString(CLAIM_NAME), CLAIM_NAME),
                requireText(jwt.getId(), "jti"),
                issuedAt,
                expiresAt,
                Boolean.TRUE.equals(jwt.getClaimAsBoolean(CLAIM_PASSWORD_CHANGE)));
    }

    private static long parseUserId(String subject) {
        try {
            return Long.parseLong(requireText(subject, "sub"));
        } catch (NumberFormatException e) {
            throw new TokenValidationException(INVALID, "토큰의 사용자 ID 형식이 올바르지 않습니다.");
        }
    }

    private static UserRole parseRole(String role) {
        try {
            return UserRole.valueOf(requireText(role, CLAIM_ROLE));
        } catch (IllegalArgumentException e) {
            throw new TokenValidationException(INVALID, "토큰의 역할 값이 올바르지 않습니다.");
        }
    }

    private static String requireText(String value, String claim) {
        if (value == null || value.isBlank()) {
            throw new TokenValidationException(INVALID, "토큰에 필수 항목(" + claim + ")이 없습니다.");
        }
        return value;
    }
}
