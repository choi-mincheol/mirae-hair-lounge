package com.hairlounge.mirae.global.config.devdb;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import java.nio.file.Path;

/**
 * 로컬 개발용 embedded PostgreSQL 자동 기동 설정. (T00-04 보완, 2026-12-01 승인)
 *
 * <p><b>목적:</b> PostgreSQL 을 설치하지 않아도 IntelliJ 에서 {@code MiraeApplication} 을 평소처럼 실행하거나
 * {@code ./gradlew bootRun} 으로 띄우면, 앱이 개발용 DB 를 스스로 켜고 끄게 한다.</p>
 *
 * <p><b>운영에서는 절대 동작하지 않는다 (세 겹 차단)</b></p>
 * <ol>
 *   <li>{@code @Profile("local")}: prod 프로파일에서는 이 설정 자체가 등록되지 않는다.</li>
 *   <li>{@code @ConditionalOnClass}: embedded-postgres 라이브러리는 {@code testAndDevelopmentOnly} 범위라
 *       운영 jar 에 들어 있지 않다. → 클래스가 없으면 설정을 건너뛴다. (클래스를 불러오기 전에 이름으로만 검사하므로 오류 없음)</li>
 *   <li>{@code mirae.dev-db.enabled=true} 일 때만 동작한다. (application-local.yml 에서만 켬, 테스트는 끔)</li>
 * </ol>
 *
 * <p>설정 값 (application-local.yml)</p>
 * <ul>
 *   <li>{@code mirae.dev-db.port}: 개발 DB 포트 (15432 — 실제 PostgreSQL 기본 포트 5432 와 겹치지 않게)</li>
 *   <li>{@code mirae.dev-db.data-dir}: 데이터 폴더 ({@code ~/.mirae/dev-pgdata}, 저장소 밖 — 재기동해도 데이터 유지)</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@Profile("local")
@ConditionalOnClass(name = LocalDevDatabaseConfig.EMBEDDED_POSTGRES_CLASS)
@ConditionalOnProperty(name = "mirae.dev-db.enabled", havingValue = "true")
public class LocalDevDatabaseConfig {

    /** embedded-postgres 핵심 클래스 이름 (운영 jar 에 없으므로 클래스 참조 대신 문자열로 검사) */
    static final String EMBEDDED_POSTGRES_CLASS = "io.zonky.test.db.postgres.embedded.EmbeddedPostgres";

    /**
     * DataSource 가 만들어질 때 개발 DB 를 먼저 띄우는 후처리기를 등록한다.
     *
     * <p>{@code static} 인 이유: BeanPostProcessor 는 다른 빈보다 먼저 만들어져야 하므로,
     * 설정 클래스 인스턴스 없이 생성되게 한다. (Spring 권장 방식, 경고 로그 방지)</p>
     */
    @Bean
    static LocalDevDatabaseStarter localDevDatabaseStarter(Environment environment) {
        int port = environment.getRequiredProperty("mirae.dev-db.port", Integer.class);
        Path dataDir = Path.of(environment.getRequiredProperty("mirae.dev-db.data-dir"));
        return new LocalDevDatabaseStarter(port, dataDir);
    }
}
