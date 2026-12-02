package com.hairlounge.mirae.global.security.jwt;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link JwtProvider} 테스트. (T01-02)
 *
 * <p>시크릿은 실행할 때마다 무작위로 만든다 (저장소에 키를 두지 않음). 시각은 고정 시계로 제어해 만료를 기다리지 않고 검증한다.
 * 위조 토큰은 JWT 라이브러리(Nimbus)로 직접 만들어 공격 상황을 재현한다.</p>
 */
class JwtProviderTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final String ISSUER = "mirae-erp";

    private final String secret = randomSecret(48);
    private final JwtProvider provider = provider(secret, ISSUER, Clock.fixed(NOW, ZoneOffset.UTC));

    // ===== 정상 =====

    @Test
    @DisplayName("발급한 토큰을 검증하면 사용자 ID·역할·세션 ID·토큰 ID·발급/만료 시각(15분)을 그대로 돌려준다")
    void createAndParseRoundTrip() {
        String token = provider.createAccessToken(7L, UserRole.ADMIN, "sid-abc", "최대표");

        AccessTokenClaims claims = provider.parse(token);

        assertThat(claims.userId()).isEqualTo(7L);
        assertThat(claims.role()).isEqualTo(UserRole.ADMIN);
        assertThat(claims.sessionId()).isEqualTo("sid-abc");
        assertThat(claims.userName()).isEqualTo("최대표");
        assertThat(claims.tokenId()).isNotBlank();
        assertThat(claims.issuedAt()).isEqualTo(NOW);
        assertThat(claims.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(claims.remainingValidity(NOW)).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    @DisplayName("비밀번호 변경 필요 표시(pwc)가 토큰에 담기고, 4개 인자 발급·표시 없는 토큰은 false 로 읽힌다 (T01-06)")
    void passwordChangeClaimRoundTrip() {
        assertThat(provider.parse(provider.createAccessToken(7L, UserRole.USER, "sid", "최대표", true)).mustChangePassword()).isTrue();
        assertThat(provider.parse(provider.createAccessToken(7L, UserRole.USER, "sid", "최대표", false)).mustChangePassword()).isFalse();
        assertThat(provider.parse(provider.createAccessToken(7L, UserRole.USER, "sid", "최대표")).mustChangePassword()).isFalse();
    }

    @Test
    @DisplayName("토큰마다 고유 ID(jti)가 달라 로그아웃 블랙리스트를 토큰 단위로 걸 수 있다")
    void tokenIdIsUnique() {
        String first = provider.createAccessToken(1L, UserRole.USER, "sid", "최대표");
        String second = provider.createAccessToken(1L, UserRole.USER, "sid", "최대표");

        assertThat(provider.parse(first).tokenId()).isNotEqualTo(provider.parse(second).tokenId());
    }

    @Test
    @DisplayName("헤더는 HS256 서명이며, 토큰 안에 시크릿이 들어가지 않는다")
    void headerAndNoSecretLeak() {
        String token = provider.createAccessToken(1L, UserRole.USER, "sid", "최대표");
        String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);

        assertThat(header).contains("\"alg\":\"HS256\"");
        assertThat(token).doesNotContain(secret);
    }

    // ===== 만료 =====

    @Test
    @DisplayName("만료 1초 전까지는 통과하고, 만료 시각이 되면 EXPIRED 로 거부한다 (재발급 판단용으로 위조와 구분)")
    void expiry() {
        String token = provider.createAccessToken(1L, UserRole.USER, "sid", "최대표");

        JwtProvider justBefore = provider(secret, ISSUER, Clock.fixed(NOW.plus(Duration.ofMinutes(15)).minusSeconds(1), ZoneOffset.UTC));
        JwtProvider atExpiry = provider(secret, ISSUER, Clock.fixed(NOW.plus(Duration.ofMinutes(15)), ZoneOffset.UTC));

        assertThat(justBefore.parse(token).userId()).isEqualTo(1L);
        assertReason(() -> atExpiry.parse(token), TokenValidationException.Reason.EXPIRED);
    }

    // ===== 위조·변조 =====

    @Test
    @DisplayName("내용(payload)을 바꿔치기한 토큰은 서명이 맞지 않아 INVALID (예: 일반 사용자가 ADMIN 으로 위조)")
    void tamperedPayloadIsRejected() throws Exception {
        String token = provider.createAccessToken(2L, UserRole.USER, "sid", "최대표");
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                        .replace("\"USER\"", "\"ADMIN\"").getBytes(StandardCharsets.UTF_8));

        assertReason(() -> provider.parse(parts[0] + "." + forgedPayload + "." + parts[2]), TokenValidationException.Reason.INVALID);
    }

    @Test
    @DisplayName("다른 시크릿으로 서명한 토큰은 INVALID")
    void otherSecretIsRejected() {
        JwtProvider attacker = provider(randomSecret(48), ISSUER, Clock.fixed(NOW, ZoneOffset.UTC));
        String forged = attacker.createAccessToken(1L, UserRole.ADMIN, "sid", "최대표");

        assertReason(() -> provider.parse(forged), TokenValidationException.Reason.INVALID);
    }

    @Test
    @DisplayName("서명 없는 토큰(alg: none)은 INVALID — 대표적인 JWT 위조 공격")
    void algNoneIsRejected() {
        String header = base64Url("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = base64Url("{\"iss\":\"mirae-erp\",\"sub\":\"1\",\"role\":\"ADMIN\",\"sid\":\"s\",\"name\":\"n\",\"jti\":\"j\","
                + "\"iat\":" + NOW.getEpochSecond() + ",\"exp\":" + NOW.plusSeconds(900).getEpochSecond() + "}");

        assertReason(() -> provider.parse(header + "." + payload + "."), TokenValidationException.Reason.INVALID);
    }

    @Test
    @DisplayName("같은 시크릿이라도 HS256 이 아닌 알고리즘(HS512)으로 서명한 토큰은 INVALID")
    void otherAlgorithmIsRejected() throws Exception {
        String longSecret = randomSecret(64); // HS512 는 512bit 키가 필요
        JwtProvider strict = provider(longSecret, ISSUER, Clock.fixed(NOW, ZoneOffset.UTC));
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS512), validClaims().build());
        jwt.sign(new MACSigner(Base64.getDecoder().decode(longSecret)));

        assertReason(() -> strict.parse(jwt.serialize()), TokenValidationException.Reason.INVALID);
    }

    @Test
    @DisplayName("발급자(iss)가 다른 토큰은 같은 시크릿으로 서명했어도 INVALID")
    void otherIssuerIsRejected() {
        JwtProvider otherSystem = provider(secret, "other-system", Clock.fixed(NOW, ZoneOffset.UTC));
        String token = otherSystem.createAccessToken(1L, UserRole.USER, "sid", "최대표");

        assertReason(() -> provider.parse(token), TokenValidationException.Reason.INVALID);
    }

    @Test
    @DisplayName("필수 클레임(sid)이 없거나, 역할 값이 정해진 값이 아니거나, 사용자 ID 가 숫자가 아니면 INVALID")
    void missingOrBadClaimsAreRejected() throws Exception {
        assertReason(() -> provider.parse(sign(validClaims().claim("sid", null).build())), TokenValidationException.Reason.INVALID);
        assertReason(() -> provider.parse(sign(validClaims().claim("role", "SUPER").build())), TokenValidationException.Reason.INVALID);
        assertReason(() -> provider.parse(sign(validClaims().subject("abc").build())), TokenValidationException.Reason.INVALID);
        assertReason(() -> provider.parse(sign(validClaims().expirationTime(null).build())), TokenValidationException.Reason.INVALID);
        assertReason(() -> provider.parse(sign(validClaims().claim("name", null).build())), TokenValidationException.Reason.INVALID);
    }

    @ParameterizedTest(name = "\"{0}\" → INVALID")
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "a.b.c", "eyJhbGciOiJIUzI1NiJ9.e30.xxx", "   "})
    @DisplayName("비어 있거나 JWT 형식이 아닌 값은 INVALID")
    void malformedIsRejected(String token) {
        assertReason(() -> provider.parse(token), TokenValidationException.Reason.INVALID);
    }

    @Test
    @DisplayName("검증 실패 예외 메시지에 토큰 원문이 들어가지 않는다 (로그 노출 방지)")
    void exceptionDoesNotContainToken() {
        String forged = provider(randomSecret(48), ISSUER, Clock.fixed(NOW, ZoneOffset.UTC))
                .createAccessToken(1L, UserRole.ADMIN, "sid", "최대표");

        assertThatThrownBy(() -> provider.parse(forged))
                .isInstanceOf(TokenValidationException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(forged));
    }

    @Test
    @DisplayName("역할·세션 ID·사용자 이름 없이 발급하려 하면 거부한다 (프로그래밍 오류 방지)")
    void createRequiresRoleAndSession() {
        assertThatThrownBy(() -> provider.createAccessToken(1L, null, "sid", "최대표")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.createAccessToken(1L, UserRole.USER, " ", "최대표")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.createAccessToken(1L, UserRole.USER, "sid", " ")).isInstanceOf(IllegalArgumentException.class);
    }

    // ===== 도구 =====

    private static JwtProvider provider(String secret, String issuer, Clock clock) {
        return new JwtProvider(new JwtProperties(secret, Duration.ofMinutes(15), issuer), clock);
    }

    private static String randomSecret(int bytes) {
        byte[] key = new byte[bytes];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    /** 정상 클레임 묶음 (테스트마다 일부를 빼거나 바꿔 위조 토큰을 만든다) */
    private static JWTClaimsSet.Builder validClaims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER).subject("1").jwtID("jti-1")
                .claim("role", "USER").claim("sid", "sid-1").claim("name", "테스트")
                .issueTime(Date.from(NOW)).expirationTime(Date.from(NOW.plusSeconds(900)));
    }

    /** 테스트 대상과 같은 시크릿·HS256 으로 서명 (서명은 정상, 내용만 이상한 토큰용) */
    private String sign(JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        return jwt.serialize();
    }

    private static String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertReason(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, TokenValidationException.Reason reason) {
        assertThatThrownBy(call)
                .isInstanceOf(TokenValidationException.class)
                .satisfies(e -> assertThat(((TokenValidationException) e).getReason()).isEqualTo(reason));
    }
}
