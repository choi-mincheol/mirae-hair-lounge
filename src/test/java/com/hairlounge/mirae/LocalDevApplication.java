package com.hairlounge.mirae;

import com.hairlounge.mirae.support.db.MiraeDatabaseBootstrap;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.boot.SpringApplication;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * 로컬 개발 실행기 — PostgreSQL 을 설치하지 않고 개발 서버를 띄운다. (T00-04, 2026-12-01 승인)
 *
 * <p><b>실행:</b> {@code ./gradlew bootTestRun} (local 프로파일, http://127.0.0.1:8080)</p>
 *
 * <p>동작 순서</p>
 * <ol>
 *   <li>개발용 embedded PostgreSQL 18 을 {@code 127.0.0.1:15432} 에 띄운다.</li>
 *   <li>데이터는 {@code ~/.mirae/dev-pgdata} 에 저장한다. → 서버를 껐다 켜도 개발 데이터가 유지된다.
 *       (처음 실행할 때만 DB 를 초기화하고, 이후에는 기존 데이터를 그대로 사용)</li>
 *   <li>운영과 같은 계정({@code mirae_owner}, {@code mirae_app})과 DB({@code mirae})를 준비한다. (이미 있으면 건너뜀)</li>
 *   <li>실제 애플리케이션({@link MiraeApplication})을 실행한다. 기동 중 Flyway 가 새 마이그레이션만 적용한다.</li>
 *   <li>서버를 종료(Ctrl+C)하면 embedded PostgreSQL 도 함께 종료된다. (JVM 종료 훅)</li>
 * </ol>
 *
 * <p><b>운영 jar 에 포함되지 않는다:</b> src/test 에 있고 embedded-postgres 도 테스트 범위 의존성이므로
 * {@code bootJar} 결과물에는 이 클래스와 embedded PostgreSQL 이 들어가지 않는다. 운영은 실제 PostgreSQL 에 접속한다. (T08-03)</p>
 *
 * <p><b>보안 메모:</b> embedded PostgreSQL 은 trust 인증(비밀번호 미검사)으로 초기화되므로 루프백(127.0.0.1)에만 열고,
 * 개발용 더미 데이터만 넣는다. 실제 고객 데이터는 넣지 않는다.</p>
 *
 * <p>DB 를 처음 상태로 되돌리려면: 서버 종료 후 {@code rm -rf ~/.mirae/dev-pgdata} 를 실행하고 다시 기동한다.</p>
 */
public final class LocalDevApplication {

    /** 개발 DB 포트 — application-local.yml 의 spring.datasource.url 포트와 같아야 한다. */
    static final int DEV_DB_PORT = 15432;

    /** 개발 DB 데이터 폴더 (저장소 밖, 사용자 홈) */
    static final Path DEV_DB_DIR = Path.of(System.getProperty("user.home"), ".mirae", "dev-pgdata");

    private LocalDevApplication() {
    }

    public static void main(String[] args) throws IOException {
        failIfPreviousServerStillRunning();
        Files.createDirectories(DEV_DB_DIR.getParent());

        EmbeddedPostgres postgres = EmbeddedPostgres.builder()
                .setPort(DEV_DB_PORT)
                .setDataDirectory(DEV_DB_DIR)
                // false: 기동할 때마다 데이터를 지우지 않는다 (개발 데이터 유지)
                .setCleanDataDirectory(false)
                // 루프백에서만 접속 가능 (같은 네트워크의 다른 PC 에서 접속 불가)
                .setServerConfig("listen_addresses", "127.0.0.1")
                .start();
        MiraeDatabaseBootstrap.prepare(postgres.getPostgresDatabase());

        // Spring Boot 의 "테스트 클래스패스로 앱 실행" 방식: MiraeApplication.main 을 그대로 실행한다.
        SpringApplication.from(MiraeApplication::main).run(args);
    }

    /**
     * 이전에 띄운 개발 DB 가 아직 살아 있으면 알기 쉬운 안내와 함께 중단한다.
     *
     * <p>서버를 Ctrl+C 로 끄면 DB 도 함께 꺼지지만, 프로세스를 강제 종료(kill -9, IDE 강제 중지)하면
     * PostgreSQL 만 남아 다음 기동이 "포트 사용 중" 같은 알기 어려운 오류로 실패한다.
     * PostgreSQL 은 실행 중에 데이터 폴더에 {@code postmaster.pid}(첫 줄 = 프로세스 번호)를 남기므로 이것으로 판단한다.</p>
     */
    private static void failIfPreviousServerStillRunning() throws IOException {
        Path pidFile = DEV_DB_DIR.resolve("postmaster.pid");
        if (!Files.exists(pidFile)) {
            return;
        }
        List<String> lines = Files.readAllLines(pidFile, StandardCharsets.UTF_8);
        Optional<Long> pid = lines.isEmpty() ? Optional.empty() : parsePid(lines.getFirst());
        if (pid.isPresent() && ProcessHandle.of(pid.get()).map(ProcessHandle::isAlive).orElse(false)) {
            throw new IllegalStateException("이전에 실행한 개발 DB(PostgreSQL, PID " + pid.get() + ")가 아직 실행 중입니다. "
                    + "앱 서버가 이미 떠 있다면 그 서버를 사용하고, 아니라면 'kill " + pid.get() + "' 으로 종료한 뒤 다시 실행하세요.");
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
