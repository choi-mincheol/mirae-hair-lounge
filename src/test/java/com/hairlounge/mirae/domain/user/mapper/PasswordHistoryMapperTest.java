package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PasswordHistoryMapper} 테스트. (T01-06, 실제 PostgreSQL 18 — 각 테스트는 끝나면 롤백)
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class PasswordHistoryMapperTest {

    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    private PasswordHistoryMapper passwordHistoryMapper;
    @Autowired
    private UserMapper userMapper;

    private long userId;
    private long otherUserId;

    @BeforeEach
    void setUp() {
        userId = insertUser("history01");
        otherUserId = insertUser("history02");
    }

    @Test
    @DisplayName("최근 이력은 최신순으로 limit 개만 돌려주고, 다른 사용자의 이력은 섞이지 않는다")
    void findRecentHashesNewestFirst() {
        passwordHistoryMapper.insert(userId, "h1", T0);
        passwordHistoryMapper.insert(userId, "h3", T0.plusDays(2));
        passwordHistoryMapper.insert(userId, "h2", T0.plusDays(1));
        passwordHistoryMapper.insert(otherUserId, "other", T0.plusDays(9));

        assertThat(passwordHistoryMapper.findRecentHashes(userId, 2)).containsExactly("h3", "h2");
        assertThat(passwordHistoryMapper.findRecentHashes(userId, 10)).containsExactly("h3", "h2", "h1");
    }

    @Test
    @DisplayName("같은 시각이면 나중에 넣은 이력이 최신으로 취급된다")
    void sameTimestampUsesInsertOrder() {
        passwordHistoryMapper.insert(userId, "first", T0);
        passwordHistoryMapper.insert(userId, "second", T0);

        assertThat(passwordHistoryMapper.findRecentHashes(userId, 1)).containsExactly("second");
    }

    @Test
    @DisplayName("최신 2개만 남기고 오래된 이력을 지운다 (다른 사용자 이력은 그대로)")
    void deleteOlderThanKeepsNewest() {
        passwordHistoryMapper.insert(userId, "h1", T0);
        passwordHistoryMapper.insert(userId, "h2", T0.plusDays(1));
        passwordHistoryMapper.insert(userId, "h3", T0.plusDays(2));
        passwordHistoryMapper.insert(otherUserId, "o1", T0);
        passwordHistoryMapper.insert(otherUserId, "o2", T0.plusDays(1));
        passwordHistoryMapper.insert(otherUserId, "o3", T0.plusDays(2));

        int deleted = passwordHistoryMapper.deleteOlderThan(userId, 2);

        assertThat(deleted).isEqualTo(1);
        assertThat(passwordHistoryMapper.findRecentHashes(userId, 10)).containsExactly("h3", "h2");
        assertThat(passwordHistoryMapper.findRecentHashes(otherUserId, 10)).hasSize(3);
    }

    private long insertUser(String loginId) {
        UserInsertParam param = new UserInsertParam(loginId, "{bcrypt}x", "이력테스트", UserRole.USER, false, null, null);
        userMapper.insert(param);
        return param.getUserId();
    }
}
