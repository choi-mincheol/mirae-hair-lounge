package com.hairlounge.mirae.support.db;

import com.hairlounge.mirae.global.config.devdb.MiraeDatabaseBootstrap;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * 테스트 Spring 컨텍스트의 DB 접속 정보를 테스트용 embedded PostgreSQL 로 바꾼다. (T00-04)
 *
 * <p>테스트는 기본 프로파일(local)로 실행되어 application-local.yml 의 개발 DB(15432)를 바라본다.
 * 이 초기화기가 가장 높은 우선순위로 접속 주소를 덮어써서, 개발 DB 가 아닌 테스트 전용 DB 를 쓰게 한다.
 * → 테스트가 개발 데이터(~/.mirae/dev-pgdata)를 건드리지 않는다.
 * 또한 개발 DB 자동 기동({@code mirae.dev-db.enabled})을 꺼서, 실행 중인 개발 서버(15432)와 충돌하지 않게 한다.</p>
 *
 * <p>직접 쓰지 않고 {@link UseEmbeddedPostgres} 애너테이션으로 붙인다.</p>
 */
public class EmbeddedPostgresInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        EmbeddedPostgresTestDatabase database = EmbeddedPostgresTestDatabase.get();
        // 비밀번호는 비워 둔다: embedded PostgreSQL 은 trust 인증이라 검사하지 않는다. (MiraeDatabaseBootstrap 참고)
        Map<String, Object> properties = Map.of(
                // 개발용 DB 자동 기동(LocalDevDatabaseConfig)을 끈다 — 테스트는 아래 테스트 전용 DB 만 사용
                "mirae.dev-db.enabled", "false",
                "spring.datasource.url", database.jdbcUrl(),
                "spring.datasource.username", MiraeDatabaseBootstrap.APP_USER,
                "spring.datasource.password", "",
                "spring.flyway.user", MiraeDatabaseBootstrap.OWNER_USER,
                "spring.flyway.password", "");
        context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("embeddedPostgresTestDatabase", properties));
    }
}
