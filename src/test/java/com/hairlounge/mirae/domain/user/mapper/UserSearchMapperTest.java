package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserSortColumn;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.UserSummaryResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link UserMapper#search}·{@link UserMapper#count} 테스트. (T02-01, 실제 PostgreSQL 18 — 각 테스트는 끝나면 롤백)
 *
 * <p>같은 DB 를 쓰는 다른 테스트가 만든 계정이 있을 수 있어, 테스트마다 고유한 접두어를 검색어로 걸어 그 계정들만 본다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class UserSearchMapperTest {

    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final Sort<UserSortColumn> BY_LOGIN_ID = new Sort<>(UserSortColumn.LOGIN_ID, SortDirection.ASC);

    @Autowired
    private UserMapper userMapper;
    @Autowired
    private DataSource dataSource;

    /** 이 테스트에서 만든 계정의 고유 접두어 (영문 소문자·숫자 — 아이디 규칙) */
    private String prefix;

    @BeforeEach
    void setUp() {
        prefix = "q" + UUID.randomUUID().toString().replace("-", "").substring(0, 6);
    }

    @Test
    @DisplayName("검색어: 아이디·이름 부분 일치, 대소문자 무시 / 역할·상태 필터 / 건수와 목록이 같은 조건")
    void keywordRoleStatus() {
        insert(prefix + "admin", "최대표", UserRole.ADMIN, UserStatus.ACTIVE, null);
        insert(prefix + "staff", "김직원", UserRole.USER, UserStatus.LOCKED, null);
        insert(prefix + "part", "박알바", UserRole.USER, UserStatus.DISABLED, null);

        assertThat(loginIds(cond(prefix.toUpperCase(), null, null, null))).hasSize(3);
        assertThat(loginIds(cond(prefix + "sta", null, null, null))).containsExactly(prefix + "staff");
        assertThat(loginIds(cond(prefix, UserRole.USER, null, null))).containsExactly(prefix + "part", prefix + "staff");
        assertThat(loginIds(cond(prefix, null, UserStatus.LOCKED, null))).containsExactly(prefix + "staff");
        assertThat(userMapper.count(cond(prefix, UserRole.USER, null, null))).isEqualTo(2);
    }

    @Test
    @DisplayName("이름 검색 (한글 부분 일치)")
    void nameSearch() {
        insert(prefix + "a", prefix + "최대표", UserRole.ADMIN, UserStatus.ACTIVE, null);

        assertThat(loginIds(cond(prefix + "최대", null, null, null))).containsExactly(prefix + "a");
    }

    @Test
    @DisplayName("검색어의 % 와 _ 는 글자 그대로 — 이스케이프된 패턴으로 다른 계정과 일치하지 않음")
    void wildcardsAreLiteral() {
        insert(prefix + "abc", "이름" + prefix + "_x", UserRole.USER, UserStatus.ACTIVE, null);
        insert(prefix + "abd", "이름" + prefix + "yx", UserRole.USER, UserStatus.ACTIVE, null);

        // "_" 를 이스케이프하지 않으면 "yx" 도 일치하지만, 이스케이프하면 "_x" 만 일치
        String escaped = (prefix + "_x").replace("_", "\\_");
        assertThat(loginIds(new UserSearchCondition(escaped, null, null, null))).containsExactly(prefix + "abc");
        assertThat(loginIds(new UserSearchCondition("%" , null, null, null)).stream().filter(id -> id.startsWith(prefix)))
                .as("이스케이프하지 않은 % 는 전체와 일치 (서비스가 반드시 이스케이프해야 하는 이유)").hasSize(2);
        assertThat(userMapper.count(new UserSearchCondition("\\%" + prefix, null, null, null))).isZero();
    }

    @Test
    @DisplayName("미접속 필터: 마지막 로그인이 기준 이전이거나, 로그인 기록이 없으면 등록 일시가 기준 이전인 계정")
    void inactiveFilter() {
        insert(prefix + "old", "오래전접속", UserRole.USER, UserStatus.ACTIVE, T0.minusDays(100));
        insert(prefix + "new", "최근접속", UserRole.USER, UserStatus.ACTIVE, T0.minusDays(1));
        insert(prefix + "never", "미접속신규", UserRole.USER, UserStatus.ACTIVE, null);   // 등록 일시 = 지금
        long neverOld = insert(prefix + "neverold", "미접속오래됨", UserRole.USER, UserStatus.ACTIVE, null);
        jdbc().update("UPDATE app_user SET created_at = ? WHERE user_id = ?", T0.minusDays(200), neverOld);

        assertThat(loginIds(cond(prefix, null, null, T0.minusDays(90)))).containsExactly(prefix + "neverold", prefix + "old");
    }

    @Test
    @DisplayName("정렬: 허용 컬럼별 오름/내림, 최근 로그인 없는 계정은 방향과 관계없이 맨 뒤")
    void sorting() {
        long b = insert(prefix + "b", "가", UserRole.USER, UserStatus.ACTIVE, T0.minusDays(1));
        long a = insert(prefix + "a", "다", UserRole.USER, UserStatus.ACTIVE, null);
        long c = insert(prefix + "c", "나", UserRole.USER, UserStatus.ACTIVE, T0.minusDays(5));
        // 한 트랜잭션 안의 now() 는 같은 값이라 등록 일시를 직접 지정한다
        jdbc().update("UPDATE app_user SET created_at = ? WHERE user_id = ?", T0.minusDays(3), b);
        jdbc().update("UPDATE app_user SET created_at = ? WHERE user_id = ?", T0.minusDays(2), a);
        jdbc().update("UPDATE app_user SET created_at = ? WHERE user_id = ?", T0.minusDays(1), c);
        UserSearchCondition cond = cond(prefix, null, null, null);

        assertThat(ids(cond, new Sort<>(UserSortColumn.LOGIN_ID, SortDirection.DESC))).containsExactly(prefix + "c", prefix + "b", prefix + "a");
        assertThat(ids(cond, new Sort<>(UserSortColumn.USER_NAME, SortDirection.ASC))).containsExactly(prefix + "b", prefix + "c", prefix + "a");
        assertThat(ids(cond, new Sort<>(UserSortColumn.LAST_LOGIN_AT, SortDirection.DESC))).containsExactly(prefix + "b", prefix + "c", prefix + "a");
        assertThat(ids(cond, new Sort<>(UserSortColumn.LAST_LOGIN_AT, SortDirection.ASC))).containsExactly(prefix + "c", prefix + "b", prefix + "a");
        assertThat(ids(cond, new Sort<>(UserSortColumn.CREATED_AT, SortDirection.ASC))).containsExactly(prefix + "b", prefix + "a", prefix + "c");
        assertThat(ids(cond, new Sort<>(UserSortColumn.CREATED_AT, SortDirection.DESC))).containsExactly(prefix + "c", prefix + "a", prefix + "b");
    }

    @Test
    @DisplayName("페이지: LIMIT/OFFSET 으로 나눠 가져오고 페이지 사이에 겹치거나 빠지는 행이 없다")
    void paging() {
        for (int i = 0; i < 5; i++) {
            insert(prefix + i, "페이지" + i, UserRole.USER, UserStatus.ACTIVE, null);
        }
        UserSearchCondition cond = cond(prefix, null, null, null);

        List<String> first = userMapper.search(cond, BY_LOGIN_ID, 2, 0).stream().map(UserSummaryResponse::loginId).toList();
        List<String> second = userMapper.search(cond, BY_LOGIN_ID, 2, 2).stream().map(UserSummaryResponse::loginId).toList();
        List<String> third = userMapper.search(cond, BY_LOGIN_ID, 2, 4).stream().map(UserSummaryResponse::loginId).toList();

        assertThat(first).containsExactly(prefix + 0, prefix + 1);
        assertThat(second).containsExactly(prefix + 2, prefix + 3);
        assertThat(third).containsExactly(prefix + 4);
        assertThat(userMapper.count(cond)).isEqualTo(5);
    }

    @Test
    @DisplayName("목록 항목에 모든 요약 칼럼이 매핑된다 (비밀번호 해시는 칼럼 자체가 없음)")
    void mapping() {
        insert(prefix + "map", "매핑", UserRole.ADMIN, UserStatus.ACTIVE, T0);

        UserSummaryResponse row = userMapper.search(cond(prefix, null, null, null), BY_LOGIN_ID, 10, 0).getFirst();

        assertThat(row.userId()).isPositive();
        assertThat(row.userName()).isEqualTo("매핑");
        assertThat(row.role()).isEqualTo(UserRole.ADMIN);
        assertThat(row.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(row.mustChangePassword()).isTrue();
        assertThat(row.lastLoginAt()).isAtSameInstantAs(T0);
        assertThat(row.createdAt()).isNotNull();
        assertThat(UserSummaryResponse.class.getRecordComponents()).noneMatch(c -> c.getName().toLowerCase().contains("hash"));
    }

    // ===== 도구 =====

    private long insert(String loginId, String userName, UserRole role, UserStatus status, OffsetDateTime lastLoginAt) {
        UserInsertParam param = new UserInsertParam(loginId, "{bcrypt}x", userName, role, true, null, null);
        userMapper.insert(param);
        jdbc().update("UPDATE app_user SET status = ?, last_login_at = ? WHERE user_id = ?", status.name(), lastLoginAt,
                param.getUserId());
        return param.getUserId();
    }

    private static UserSearchCondition cond(String keyword, UserRole role, UserStatus status, OffsetDateTime inactiveBefore) {
        return new UserSearchCondition(keyword, role, status, inactiveBefore);
    }

    private List<String> loginIds(UserSearchCondition cond) {
        return ids(cond, BY_LOGIN_ID);
    }

    private List<String> ids(UserSearchCondition cond, Sort<UserSortColumn> sort) {
        return userMapper.search(cond, sort, 100, 0).stream().map(UserSummaryResponse::loginId).toList();
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }
}
