package com.hairlounge.mirae.domain.auth.mapper;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LoginHistoryMapper} 테스트. (T01-08, 실제 PostgreSQL 18 — 각 테스트는 끝나면 롤백)
 *
 * <p>앱 계정의 수정·삭제 불가(위변조 방지)는 {@code UserSchemaTest} 에서 검증한다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class LoginHistoryMapperTest {

    @Autowired
    private LoginHistoryMapper mapper;
    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("모든 칼럼이 저장되고 발생 일시는 DB 기본값으로 채워진다")
    void insertStoresAllColumns() {
        int inserted = mapper.insert(42L, "mapper01", LoginEventType.LOGIN_FAIL, LoginFailReason.BAD_CREDENTIALS,
                "192.168.0.10", "Chrome/1");

        Map<String, Object> row = new JdbcTemplate(dataSource).queryForMap(
                "SELECT * FROM login_history WHERE login_id = 'mapper01'");
        assertThat(inserted).isEqualTo(1);
        assertThat(row).containsEntry("user_id", 42L)
                .containsEntry("event_type", "LOGIN_FAIL")
                .containsEntry("fail_reason", "BAD_CREDENTIALS")
                .containsEntry("client_ip", "192.168.0.10")
                .containsEntry("user_agent", "Chrome/1");
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    @DisplayName("없는 아이디 시도: 사용자 ID·실패 사유·브라우저 정보 없이도 저장된다")
    void insertWithNulls() {
        mapper.insert(null, "mapper02", LoginEventType.LOGOUT, null, "::1", null);

        Integer count = new JdbcTemplate(dataSource).queryForObject(
                "SELECT count(*) FROM login_history WHERE login_id = 'mapper02' AND user_id IS NULL AND fail_reason IS NULL",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("Java enum 값이 모두 DB CHECK 제약에 허용된다 (enum 과 제약이 어긋나면 실패)")
    void allEnumValuesAcceptedByDb() {
        for (LoginEventType type : LoginEventType.values()) {
            mapper.insert(1L, "enum-" + type.name().toLowerCase(), type, null, "127.0.0.1", null);
        }
        for (LoginFailReason reason : LoginFailReason.values()) {
            mapper.insert(1L, "reason-" + reason.name().toLowerCase(), LoginEventType.LOGIN_FAIL, reason, "127.0.0.1", null);
        }

        Integer count = new JdbcTemplate(dataSource).queryForObject(
                "SELECT count(*) FROM login_history WHERE login_id LIKE 'enum-%' OR login_id LIKE 'reason-%'", Integer.class);
        assertThat(count).isEqualTo(LoginEventType.values().length + LoginFailReason.values().length);
    }
}
