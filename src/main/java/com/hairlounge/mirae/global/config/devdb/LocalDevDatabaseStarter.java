package com.hairlounge.mirae.global.config.devdb;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.config.BeanPostProcessor;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * 로컬 개발용 embedded PostgreSQL 18 을 앱과 함께 켜고 끄는 컴포넌트. (T00-04 보완)
 * 등록 조건은 {@link LocalDevDatabaseConfig} 참고 — local 프로파일 + 라이브러리 존재 + {@code mirae.dev-db.enabled=true}.
 *
 * <p><b>켜는 시점:</b> 앱의 DataSource 빈이 만들어지는 순간(초기화 직전)에 DB 를 띄운다.
 * DataSource 는 첫 접속 시점에 실제로 연결하고, Flyway 마이그레이션은 그 이후에 실행되므로
 * "DB 기동 → 계정 준비 → 마이그레이션 → 앱 기동" 순서가 보장된다.
 * DataSource 가 없는 테스트(예: {@code @WebMvcTest})에서는 DB 를 띄우지 않는다.</p>
 *
 * <p><b>끄는 시점:</b> 앱이 종료될 때(IntelliJ Stop, Ctrl+C, SIGTERM) Spring 이 {@link #destroy()} 를 호출해 함께 종료한다.
 * 커넥션 풀이 먼저 닫힌 뒤 DB 가 꺼지도록 JVM 종료 훅은 쓰지 않고 Spring 의 종료 순서를 따른다.</p>
 *
 * <p><b>보안 메모:</b> embedded PostgreSQL 은 trust 인증(비밀번호 미검사)으로 초기화되므로 루프백(127.0.0.1)에만 열고
 * 개발용 더미 데이터만 넣는다. 실제 고객 데이터는 넣지 않는다. (운영은 실제 PostgreSQL + scram-sha-256, T08-03)</p>
 *
 * <p>DB 를 처음 상태로 되돌리려면: 앱 종료 후 데이터 폴더를 지우고 다시 기동한다 —
 * macOS {@code rm -rf ~/.mirae/dev-pgdata}, Windows {@code %USERPROFILE%\.mirae\dev-pgdata} 폴더 삭제.</p>
 */
public class LocalDevDatabaseStarter implements BeanPostProcessor, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(LocalDevDatabaseStarter.class);

    private final int port;
    private final Path dataDir;

    /** 기동된 DB. 아직 띄우지 않았으면 null */
    private EmbeddedPostgres postgres;

    public LocalDevDatabaseStarter(int port, Path dataDir) {
        this.port = port;
        this.dataDir = dataDir;
    }

    /** DataSource 빈이 초기화되기 직전에 개발 DB 를 띄운다. 그 외 빈은 그대로 통과시킨다. */
    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) {
        if (bean instanceof DataSource) {
            start();
        }
        return bean;
    }

    /**
     * 개발 DB 를 띄우고 계정·DB 를 준비한다. 이미 띄웠으면 아무것도 하지 않는다.
     *
     * @throws IllegalStateException 이전에 띄운 개발 DB 가 아직 살아 있는 경우 (PID 와 종료 방법 안내)
     */
    synchronized void start() {
        if (postgres != null) {
            return;
        }
        try {
            failIfPreviousServerStillRunning();
            Files.createDirectories(dataDir.getParent());
            postgres = EmbeddedPostgres.builder()
                    .setPort(port)
                    .setDataDirectory(dataDir)
                    // false: 기동할 때마다 데이터를 지우지 않는다 (개발 데이터 유지). 처음 한 번만 초기화(initdb)한다.
                    .setCleanDataDirectory(false)
                    // 루프백에서만 접속 가능 (같은 네트워크의 다른 PC 에서 접속 불가)
                    .setServerConfig("listen_addresses", "127.0.0.1")
                    // 종료는 Spring 이 destroy() 로 처리한다. (커넥션 풀 → DB 순서로 종료)
                    .setRegisterShutdownHook(false)
                    .start();
        } catch (IOException e) {
            throw new UncheckedIOException("개발용 embedded PostgreSQL 기동 실패 (포트 " + port + ")", e);
        }
        MiraeDatabaseBootstrap.prepare(postgres.getPostgresDatabase());
        log.info("개발용 embedded PostgreSQL 기동 완료: 127.0.0.1:{} (데이터 폴더: {})", port, dataDir);
    }

    /** 앱 종료 시 개발 DB 도 함께 종료한다. */
    @Override
    public synchronized void destroy() throws IOException {
        if (postgres != null) {
            postgres.close();
            postgres = null;
            log.info("개발용 embedded PostgreSQL 종료");
        }
    }

    /**
     * 이전에 띄운 개발 DB 가 아직 살아 있으면 알기 쉬운 안내와 함께 중단한다.
     *
     * <p>앱을 정상 종료하면 DB 도 함께 꺼지지만, 강제 종료(kill -9, IntelliJ Stop 연타)하면 PostgreSQL 만 남아
     * 다음 기동이 "포트 사용 중" 같은 알기 어려운 오류로 실패한다.
     * PostgreSQL 은 실행 중에 데이터 폴더에 {@code postmaster.pid}(첫 줄 = 프로세스 번호)를 남기므로 이것으로 판단한다.
     * 남은 프로세스를 자동으로 죽이지 않는 이유: 다른 목적으로 띄운 서버일 수 있어 사람이 확인하고 종료하게 한다.</p>
     */
    private void failIfPreviousServerStillRunning() throws IOException {
        Path pidFile = dataDir.resolve("postmaster.pid");
        if (!Files.exists(pidFile)) {
            return;
        }
        List<String> lines = Files.readAllLines(pidFile, StandardCharsets.UTF_8);
        Optional<Long> pid = lines.isEmpty() ? Optional.empty() : parsePid(lines.getFirst());
        if (pid.isPresent() && ProcessHandle.of(pid.get()).map(ProcessHandle::isAlive).orElse(false)) {
            throw new IllegalStateException("이전에 실행한 개발 DB(PostgreSQL, PID " + pid.get() + ")가 아직 실행 중입니다. "
                    + "다른 곳에서 앱 서버가 이미 떠 있다면 그 서버를 종료하고, 아니라면 개발 DB 를 종료한 뒤 다시 실행하세요 "
                    + "(macOS: 'kill " + pid.get() + "', Windows: 'taskkill /PID " + pid.get() + " /F').");
        }
        // 프로세스가 없는데 파일만 남은 경우(비정상 종료 흔적)는 PostgreSQL 이 기동 시 스스로 정리하므로 그대로 진행한다.
    }

    private static Optional<Long> parsePid(String line) {
        try {
            return Optional.of(Long.parseLong(line.trim()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
