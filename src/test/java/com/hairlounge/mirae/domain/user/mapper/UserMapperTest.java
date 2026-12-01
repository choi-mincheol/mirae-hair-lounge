package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DuplicateKeyException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link UserMapper} 테스트. (T01-01, 실제 PostgreSQL 18 — 각 테스트는 끝나면 롤백)
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class UserMapperTest {

    private static final String HASH = "{bcrypt}$2a$12$abcdefghijklmnopqrstuuJ8kq9Y3Zq0F5r9oQhG8n2c1m4b6v7xW";

    @Autowired
    private UserMapper userMapper;

    @Test
    @DisplayName("사용자를 등록하면 DB 가 만든 사용자 ID 가 파라미터에 채워진다")
    void insertFillsGeneratedId() {
        UserInsertParam param = newUser("insert01", UserRole.ADMIN);

        int inserted = userMapper.insert(param);

        assertThat(inserted).isEqualTo(1);
        assertThat(param.getUserId()).isNotNull().isPositive();
    }

    @Test
    @DisplayName("아이디로 조회하면 모든 컬럼이 AppUser 로 매핑된다 (enum·시각·DB 기본값 포함)")
    void findByLoginIdMapsAllColumns() {
        OffsetDateTime changedAt = OffsetDateTime.of(2026, 12, 1, 9, 30, 0, 0, ZoneOffset.ofHours(9));
        UserInsertParam param = new UserInsertParam("mapping01", HASH, "최대표", UserRole.ADMIN, true, changedAt, null);
        userMapper.insert(param);

        AppUser user = userMapper.findByLoginId("mapping01").orElseThrow();

        assertThat(user.userId()).isEqualTo(param.getUserId());
        assertThat(user.loginId()).isEqualTo("mapping01");
        assertThat(user.passwordHash()).isEqualTo(HASH);
        assertThat(user.userName()).isEqualTo("최대표");
        assertThat(user.role()).isEqualTo(UserRole.ADMIN);
        // DB 기본값
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.failedLoginCount()).isZero();
        assertThat(user.lockedUntil()).isNull();
        assertThat(user.mustChangePassword()).isTrue();
        // TIMESTAMPTZ 는 UTC 로 저장되므로 같은 순간인지로 비교한다
        assertThat(user.passwordChangedAt()).isAtSameInstantAs(changedAt);
        assertThat(user.lastLoginAt()).isNull();
        assertThat(user.createdAt()).isCloseTo(OffsetDateTime.now(), org.assertj.core.api.Assertions.within(1, ChronoUnit.MINUTES));
        assertThat(user.createdBy()).isNull();
        assertThat(user.updatedAt()).isNotNull();
    }

    @Test
    @DisplayName("사용자 ID 로 조회할 수 있고, 등록자 ID 가 등록자·수정자에 함께 기록된다")
    void findByIdReturnsUserWithAuditColumns() {
        UserInsertParam param = new UserInsertParam("byid0001", HASH, "김직원", UserRole.USER, false, null, 1L);
        userMapper.insert(param);

        AppUser user = userMapper.findById(param.getUserId()).orElseThrow();

        assertThat(user.loginId()).isEqualTo("byid0001");
        assertThat(user.role()).isEqualTo(UserRole.USER);
        assertThat(user.mustChangePassword()).isFalse();
        assertThat(user.createdBy()).isEqualTo(1L);
        assertThat(user.updatedBy()).isEqualTo(1L);
    }

    @Test
    @DisplayName("없는 아이디·ID 로 조회하면 빈 결과를 돌려준다 (예외 아님)")
    void notFoundReturnsEmpty() {
        assertThat(userMapper.findByLoginId("nosuchuser")).isEmpty();
        assertThat(userMapper.findById(Long.MAX_VALUE)).isEmpty();
    }

    @Test
    @DisplayName("아이디는 대소문자를 구분해 저장된 그대로만 조회된다 (DB 에는 소문자만 존재)")
    void loginIdLookupIsExact() {
        userMapper.insert(newUser("exact001", UserRole.USER));

        assertThat(userMapper.findByLoginId("EXACT001")).isEmpty();
        assertThat(userMapper.findByLoginId("exact001")).isPresent();
    }

    @Test
    @DisplayName("이미 있는 아이디로 등록하면 DuplicateKeyException 이 발생한다 (공통 409 처리 대상)")
    void duplicateLoginIdThrowsDuplicateKey() {
        userMapper.insert(newUser("dupmap01", UserRole.USER));

        assertThatThrownBy(() -> userMapper.insert(newUser("dupmap01", UserRole.ADMIN)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("AppUser·UserInsertParam 을 문자열로 출력해도 비밀번호 해시는 보이지 않는다 (로그 노출 방지, ISMS L-4)")
    void toStringHidesPasswordHash() {
        UserInsertParam param = newUser("tostr001", UserRole.USER);
        userMapper.insert(param);
        AppUser user = userMapper.findById(param.getUserId()).orElseThrow();

        assertThat(user.toString()).doesNotContain(HASH).contains("[PROTECTED]").contains("tostr001");
        assertThat(param.toString()).doesNotContain(HASH).contains("[PROTECTED]");
    }

    private static UserInsertParam newUser(String loginId, UserRole role) {
        return new UserInsertParam(loginId, HASH, "테스트", role, true, null, null);
    }
}
