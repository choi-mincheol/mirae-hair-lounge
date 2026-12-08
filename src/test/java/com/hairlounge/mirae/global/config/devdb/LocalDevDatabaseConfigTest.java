package com.hairlounge.mirae.global.config.devdb;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 로컬 개발용 embedded PostgreSQL 자동 기동 설정 테스트. (T00-04 보완)
 *
 * <p>검증 목적</p>
 * <ul>
 *   <li>local 프로파일로 앱을 띄우면 DataSource 생성 시 개발 DB 가 자동으로 켜지고, 앱 종료 시 함께 꺼지는지</li>
 *   <li><b>운영(prod 프로파일, 라이브러리 없는 운영 jar)에서는 절대 동작하지 않는지</b></li>
 *   <li>이전에 띄운 개발 DB 가 남아 있으면 알기 쉬운 안내와 함께 기동을 멈추는지</li>
 * </ul>
 *
 * <p>개발 서버(15432)·개발 데이터(~/.mirae/dev-pgdata)와 충돌하지 않도록 빈 포트와 임시 폴더를 쓴다.</p>
 */
class LocalDevDatabaseConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(LocalDevDatabaseConfig.class);

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("local 프로파일이면 DataSource 생성 시 개발 DB 가 켜지고, 앱 계정으로 접속되며, 앱 종료 시 함께 꺼진다")
    void startsWithDataSourceAndStopsWithContext() throws IOException {
        int port = freePort();
        Path dataDir = tempDir.resolve("dev-pgdata");

        runner.withPropertyValues(localProperties(port, dataDir))
                .withUserConfiguration(DataSourceConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(LocalDevDatabaseStarter.class);
                    JdbcTemplate jdbc = new JdbcTemplate(context.getBean(DataSource.class));
                    // 운영과 같은 계정 분리가 준비되어 있어 앱 계정(mirae_app)으로 업무 DB(mirae)에 접속된다
                    assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo("mirae_app");
                    assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("mirae");
                });

        // 컨텍스트(앱)가 종료되면 DB 도 꺼져 포트가 비어야 한다
        assertThat(isPortFree(port)).as("앱 종료 후 개발 DB 포트가 해제되어야 한다").isTrue();
        // 데이터 폴더는 남아 있어 다음 기동 때 그대로 쓴다 (개발 데이터 유지)
        assertThat(dataDir.resolve("PG_VERSION")).exists();
    }

    @Test
    @DisplayName("DataSource 가 없는 컨텍스트(예: @WebMvcTest)에서는 개발 DB 를 띄우지 않는다")
    void doesNotStartWithoutDataSource() throws IOException {
        int port = freePort();
        Path dataDir = tempDir.resolve("dev-pgdata");

        runner.withPropertyValues(localProperties(port, dataDir))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(isPortFree(port)).isTrue();
                    assertThat(dataDir).doesNotExist();
                });
    }

    @Test
    @DisplayName("prod 프로파일이면 개발 DB 설정이 등록되지 않는다")
    void notRegisteredInProdProfile() {
        runner.withPropertyValues("spring.profiles.active=prod", "mirae.dev-db.enabled=true",
                        "mirae.dev-db.port=15432", "mirae.dev-db.data-dir=" + tempDir)
                .run(context -> assertThat(context).doesNotHaveBean(LocalDevDatabaseStarter.class));
    }

    @Test
    @DisplayName("embedded-postgres 라이브러리가 없으면(운영 jar) local 프로파일이어도 개발 DB 설정이 등록되지 않는다")
    void notRegisteredWithoutLibrary() throws IOException {
        // 운영 jar 에는 testAndDevelopmentOnly 범위인 embedded-postgres 가 빠져 있는 상황을 흉내 낸다
        runner.withClassLoader(new FilteredClassLoader(EmbeddedPostgres.class))
                .withPropertyValues(localProperties(freePort(), tempDir.resolve("dev-pgdata")))
                .run(context -> assertThat(context).doesNotHaveBean(LocalDevDatabaseStarter.class));
    }

    @Test
    @DisplayName("mirae.dev-db.enabled=false 면 개발 DB 설정이 등록되지 않는다 (테스트·실제 PostgreSQL 사용 시)")
    void notRegisteredWhenDisabled() throws IOException {
        runner.withPropertyValues(localProperties(freePort(), tempDir.resolve("dev-pgdata")))
                .withPropertyValues("mirae.dev-db.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(LocalDevDatabaseStarter.class));
    }

    @Test
    @DisplayName("이전에 띄운 개발 DB 프로세스가 살아 있으면 PID 와 종료 방법(macOS kill · Windows taskkill)을 안내하고 기동을 멈춘다")
    void failsWithGuidanceWhenPreviousServerAlive() throws IOException {
        Path dataDir = tempDir.resolve("dev-pgdata");
        Files.createDirectories(dataDir);
        // 살아 있는 프로세스 번호로 현재 JVM 의 PID 를 사용해 "DB 가 남아 있는 상황"을 만든다
        long alivePid = ProcessHandle.current().pid();
        Files.writeString(dataDir.resolve("postmaster.pid"), alivePid + "\n", StandardCharsets.UTF_8);

        runner.withPropertyValues(localProperties(freePort(), dataDir))
                .withUserConfiguration(DataSourceConfig.class)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootMessage(context.getStartupFailure()))
                            .contains("PID " + alivePid)
                            .contains("kill " + alivePid)
                            .contains("taskkill /PID " + alivePid + " /F");
                });
    }

    /** local 프로파일 + 개발 DB 사용 + 테스트 전용 포트·폴더 */
    private static String[] localProperties(int port, Path dataDir) {
        return new String[]{
                "spring.profiles.active=local",
                "mirae.dev-db.enabled=true",
                "mirae.dev-db.port=" + port,
                "mirae.dev-db.data-dir=" + dataDir,
                "test.datasource.url=jdbc:postgresql://127.0.0.1:" + port + "/mirae"
        };
    }

    /** 비어 있는 포트를 하나 고른다. */
    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static boolean isPortFree(int port) {
        try (ServerSocket ignored = new ServerSocket(port, 0, InetAddress.getLoopbackAddress())) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage();
    }

    /** 앱의 DataSource 를 흉내 내는 테스트용 설정 (앱 실행 계정 mirae_app 으로 접속) */
    @Configuration(proxyBeanMethods = false)
    static class DataSourceConfig {

        @Bean
        DataSource dataSource(org.springframework.core.env.Environment environment) {
            return new DriverManagerDataSource(environment.getRequiredProperty("test.datasource.url"),
                    MiraeDatabaseBootstrap.APP_USER, "");
        }
    }
}
