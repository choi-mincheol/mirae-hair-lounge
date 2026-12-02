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
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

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

    private JdbcTemplate jdbcTemplate;

    @Autowired
    void setDataSource(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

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

    // ===== 로그인 실패·잠금·성공 기록 (T01-03) =====

    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC);

    @Test
    @DisplayName("로그인 실패를 기록하면 실패 횟수가 1씩 늘고, 한도(5) 전까지는 ACTIVE 로 남는다")
    void recordLoginFailureIncreasesCount() {
        long userId = insert("fail0001");

        for (int i = 1; i <= 4; i++) {
            userMapper.recordLoginFailure(userId, 5, T0.plusMinutes(30), T0);
            AppUser user = userMapper.findById(userId).orElseThrow();
            assertThat(user.failedLoginCount()).isEqualTo(i);
            assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.lockedUntil()).isNull();
        }
    }

    @Test
    @DisplayName("실패 횟수가 한도(5)에 도달하는 순간 같은 문장에서 LOCKED 가 되고 해제 예정 시각이 기록된다")
    void recordLoginFailureLocksAtThreshold() {
        long userId = insert("fail0002");
        for (int i = 0; i < 5; i++) {
            userMapper.recordLoginFailure(userId, 5, T0.plusMinutes(30), T0);
        }

        AppUser user = userMapper.findById(userId).orElseThrow();
        assertThat(user.failedLoginCount()).isEqualTo(5);
        assertThat(user.status()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.lockedUntil()).isAtSameInstantAs(T0.plusMinutes(30));
        assertThat(user.updatedAt()).isAtSameInstantAs(T0);
    }

    @Test
    @DisplayName("잠금 해제는 잠금 시간이 지난 경우에만 되고, 풀리면 실패 횟수가 0 으로 초기화된다")
    void releaseExpiredLockOnlyWhenExpired() {
        long userId = insert("lock0001");
        for (int i = 0; i < 5; i++) {
            userMapper.recordLoginFailure(userId, 5, T0.plusMinutes(30), T0);
        }

        assertThat(userMapper.releaseExpiredLock(userId, T0.plusMinutes(29))).as("잠금 시간이 남음").isZero();
        assertThat(userMapper.findById(userId).orElseThrow().status()).isEqualTo(UserStatus.LOCKED);

        assertThat(userMapper.releaseExpiredLock(userId, T0.plusMinutes(30))).as("잠금 시간 도달").isEqualTo(1);
        AppUser user = userMapper.findById(userId).orElseThrow();
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.failedLoginCount()).isZero();
        assertThat(user.lockedUntil()).isNull();
    }

    @Test
    @DisplayName("잠기지 않은 계정에는 잠금 해제가 아무것도 바꾸지 않는다 (비활성 계정을 실수로 살리지 않음)")
    void releaseExpiredLockIgnoresNonLockedUser() {
        long userId = insert("lock0002");

        assertThat(userMapper.releaseExpiredLock(userId, T0)).isZero();
    }

    @Test
    @DisplayName("로그인 성공을 기록하면 실패 횟수 0, 최근 로그인 시각이 저장된다")
    void recordLoginSuccessResetsCount() {
        long userId = insert("succ0001");
        userMapper.recordLoginFailure(userId, 5, T0.plusMinutes(30), T0);
        userMapper.recordLoginFailure(userId, 5, T0.plusMinutes(30), T0);

        userMapper.recordLoginSuccess(userId, T0.plusMinutes(1));

        AppUser user = userMapper.findById(userId).orElseThrow();
        assertThat(user.failedLoginCount()).isZero();
        assertThat(user.lastLoginAt()).isAtSameInstantAs(T0.plusMinutes(1));
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
    }

    private long insert(String loginId) {
        UserInsertParam param = newUser(loginId, UserRole.USER);
        userMapper.insert(param);
        return param.getUserId();
    }

    @Test
    @DisplayName("비밀번호 변경: 새 해시·변경 시각 저장, 변경 필요 해제, 수정자 기록 (T01-06)")
    void updatePassword() {
        UserInsertParam param = newUser("pwchange01", UserRole.USER);
        userMapper.insert(param);
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 2, 10, 0, 0, 0, ZoneOffset.UTC);

        int updated = userMapper.updatePassword(param.getUserId(), "{bcrypt}new-hash", now, param.getUserId());

        AppUser user = userMapper.findById(param.getUserId()).orElseThrow();
        assertThat(updated).isEqualTo(1);
        assertThat(user.passwordHash()).isEqualTo("{bcrypt}new-hash");
        assertThat(user.mustChangePassword()).isFalse();
        assertThat(user.passwordChangedAt()).isAtSameInstantAs(now);
        assertThat(user.updatedBy()).isEqualTo(param.getUserId());
    }

    // ===== T02-02 관리자 수정·초기화·관리자 잠금 =====

    @Test
    @DisplayName("관리자 수정: 보낸 항목만 바뀌고, clearLock 이면 실패 횟수·잠금 시각을 비운다")
    void updateByAdmin() {
        long userId = insertLocked("adminupd01");
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 2, 10, 0, 0, 0, ZoneOffset.UTC);

        userMapper.updateByAdmin(userId, null, null, UserStatus.ACTIVE, true, now, 99L);

        AppUser unlocked = userMapper.findById(userId).orElseThrow();
        assertThat(unlocked.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(unlocked.failedLoginCount()).isZero();
        assertThat(unlocked.lockedUntil()).isNull();
        assertThat(unlocked.userName()).isEqualTo("테스트");
        assertThat(unlocked.role()).isEqualTo(UserRole.USER);
        assertThat(unlocked.updatedBy()).isEqualTo(99L);

        userMapper.updateByAdmin(userId, "새이름", UserRole.ADMIN, null, false, now, 99L);
        AppUser renamed = userMapper.findById(userId).orElseThrow();
        assertThat(renamed.userName()).isEqualTo("새이름");
        assertThat(renamed.role()).isEqualTo(UserRole.ADMIN);
        assertThat(renamed.status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("비밀번호 초기화: 새 해시·변경 강제·실패 0, 잠긴 계정은 ACTIVE, 비활성 계정은 그대로")
    void resetPasswordByAdmin() {
        long locked = insertLocked("adminrst01");
        long disabled = insertLocked("adminrst02");
        jdbcTemplate.update("UPDATE app_user SET status = 'DISABLED' WHERE user_id = ?", disabled);
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 2, 10, 0, 0, 0, ZoneOffset.UTC);

        userMapper.resetPasswordByAdmin(locked, "{bcrypt}temp", now, 99L);
        userMapper.resetPasswordByAdmin(disabled, "{bcrypt}temp", now, 99L);

        AppUser a = userMapper.findById(locked).orElseThrow();
        assertThat(a.passwordHash()).isEqualTo("{bcrypt}temp");
        assertThat(a.mustChangePassword()).isTrue();
        assertThat(a.passwordChangedAt()).isAtSameInstantAs(now);
        assertThat(a.failedLoginCount()).isZero();
        assertThat(a.lockedUntil()).isNull();
        assertThat(a.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(userMapper.findById(disabled).orElseThrow().status()).isEqualTo(UserStatus.DISABLED);
    }

    @Test
    @DisplayName("관리자 행 잠금: 비활성이 아닌 관리자만(잠긴 관리자 포함) 사용자 ID 순으로 돌려준다")
    void lockActiveAdmins() {
        long active = insertWithRole("lockadm01", UserRole.ADMIN);
        long lockedAdmin = insertWithRole("lockadm02", UserRole.ADMIN);
        long disabledAdmin = insertWithRole("lockadm03", UserRole.ADMIN);
        long normal = insertWithRole("lockusr01", UserRole.USER);
        jdbcTemplate.update("UPDATE app_user SET status = 'LOCKED' WHERE user_id = ?", lockedAdmin);
        jdbcTemplate.update("UPDATE app_user SET status = 'DISABLED' WHERE user_id = ?", disabledAdmin);

        var ids = userMapper.lockActiveAdmins();

        assertThat(ids).contains(active, lockedAdmin).doesNotContain(disabledAdmin, normal);
        assertThat(ids).isSorted();
    }

    private long insertLocked(String loginId) {
        UserInsertParam param = newUser(loginId, UserRole.USER);
        userMapper.insert(param);
        jdbcTemplate.update("UPDATE app_user SET status = 'LOCKED', failed_login_count = 5, locked_until = now() + interval '30 minutes' WHERE user_id = ?",
                param.getUserId());
        return param.getUserId();
    }

    private long insertWithRole(String loginId, UserRole role) {
        UserInsertParam param = newUser(loginId, role);
        userMapper.insert(param);
        return param.getUserId();
    }

    private static UserInsertParam newUser(String loginId, UserRole role) {
        return new UserInsertParam(loginId, HASH, "테스트", role, true, null, null);
    }
}
