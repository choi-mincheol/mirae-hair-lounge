package com.hairlounge.mirae.support.db;

import com.hairlounge.mirae.global.config.devdb.MiraeDatabaseBootstrap;
import com.hairlounge.mirae.support.db.DatabaseInfoMapper.DatabaseInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MyBatis 설정 검증 테스트. (T00-04)
 *
 * <p>이후 도메인 Mapper 테스트(예: ProductMapperTest)는 이 클래스와 같은 3개 애너테이션 조합을 쓴다.</p>
 * <ul>
 *   <li>{@code @MybatisTest}: MyBatis·DataSource·Flyway 만 띄우는 가벼운 테스트 (각 테스트는 끝나면 롤백)</li>
 *   <li>{@code @AutoConfigureTestDatabase(replace = NONE)}: 기본 동작인 "임베디드 H2 로 바꿔치기"를 막는다</li>
 *   <li>{@link UseEmbeddedPostgres}: 테스트용 PostgreSQL 18 에 접속</li>
 * </ul>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class MybatisMapperTest {

    @Autowired
    private DatabaseInfoMapper databaseInfoMapper;

    @Test
    @DisplayName("XML Mapper 가 등록되고, snake_case 컬럼이 record 의 camelCase 인자로 이름 기준 매핑된다")
    void xmlMapperMapsSnakeCaseColumnsToRecord() {
        DatabaseInfo info = databaseInfoMapper.selectDatabaseInfo();

        // XML 의 컬럼 순서(버전, 스키마, 계정)가 record 인자 순서(계정, 스키마, 버전)와 달라도
        // 순서가 아닌 이름으로 매핑되어 각 값이 제자리에 들어가야 한다. (순서로 매핑되면 타입 변환 오류 또는 값 뒤바뀜)
        assertThat(info).isNotNull();
        assertThat(info.currentUserName()).isEqualTo("mirae_app");
        assertThat(info.currentSchemaName()).isEqualTo("mirae");
        assertThat(info.serverVersionNum()).isPositive();
    }

    @Test
    @DisplayName("앱은 실행 계정(mirae_app)으로 접속하고 기본 스키마는 mirae 이다")
    void appConnectsAsAppUserWithMiraeSchema() {
        DatabaseInfo info = databaseInfoMapper.selectDatabaseInfo();

        // 마이그레이션 계정(mirae_owner)이나 superuser 로 접속하면 안 된다 (ISMS O-3 최소 권한)
        assertThat(info.currentUserName()).isEqualTo(MiraeDatabaseBootstrap.APP_USER);
        assertThat(info.currentSchemaName()).isEqualTo("mirae");
    }

    @Test
    @DisplayName("테스트 DB 는 운영과 같은 PostgreSQL 18 이다")
    void testDatabaseIsPostgres18() {
        // H2 등 다른 DB 나 다른 메이저 버전이면 운영과 SQL 동작이 달라질 수 있다
        assertThat(databaseInfoMapper.selectDatabaseInfo().serverVersionNum()).isBetween(180000, 189999);
    }
}
