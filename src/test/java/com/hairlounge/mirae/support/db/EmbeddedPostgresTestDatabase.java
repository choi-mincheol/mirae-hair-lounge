package com.hairlounge.mirae.support.db;

import com.hairlounge.mirae.global.config.devdb.MiraeDatabaseBootstrap;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

import javax.sql.DataSource;
import java.io.IOException;

/**
 * 테스트용 embedded PostgreSQL 18 서버. (T00-04)
 *
 * <p>테스트 JVM 하나당 <b>한 번만</b> 띄우고 모든 DB 테스트가 같이 쓴다. (기동에 수 초가 걸리므로 테스트마다 띄우지 않음)</p>
 * <ul>
 *   <li>포트: 비어 있는 포트를 자동 선택 → 로컬 개발 서버(15432)가 떠 있어도 충돌하지 않는다.</li>
 *   <li>데이터: 임시 폴더에 만들고 JVM 종료 시 서버와 함께 삭제한다. (테스트 간 데이터 오염 없음)</li>
 *   <li>계정: 운영과 같이 {@code mirae_owner}/{@code mirae_app} 으로 분리한다. ({@link MiraeDatabaseBootstrap})</li>
 *   <li>스키마: Spring 컨텍스트가 뜰 때 Flyway 가 V1~ 을 적용한다. (컨텍스트마다 실행되지만 이미 적용된 버전은 건너뜀)</li>
 * </ul>
 *
 * <p>Docker(Testcontainers)를 쓰지 않는 이유: 운영·개발 PC 에 Docker 가 없다. (docs/02-architecture.md 2장)</p>
 */
public final class EmbeddedPostgresTestDatabase {

    /** 지연 초기화 + 스레드 안전: 처음 {@link #get()} 이 호출될 때 클래스가 로딩되며 한 번만 기동된다. */
    private static final class Holder {
        private static final EmbeddedPostgresTestDatabase INSTANCE = start();
    }

    private final EmbeddedPostgres postgres;

    private EmbeddedPostgresTestDatabase(EmbeddedPostgres postgres) {
        this.postgres = postgres;
    }

    /** 공유 서버를 돌려준다. (최초 호출 시 기동) */
    public static EmbeddedPostgresTestDatabase get() {
        return Holder.INSTANCE;
    }

    private static EmbeddedPostgresTestDatabase start() {
        try {
            EmbeddedPostgres postgres = EmbeddedPostgres.builder()
                    // 루프백에서만 접속 가능하게 한다. (테스트라도 외부 노출 금지)
                    .setServerConfig("listen_addresses", "127.0.0.1")
                    .start();
            MiraeDatabaseBootstrap.prepare(postgres.getPostgresDatabase());
            return new EmbeddedPostgresTestDatabase(postgres);
        } catch (IOException e) {
            throw new IllegalStateException("테스트용 embedded PostgreSQL 기동 실패", e);
        }
    }

    /** 업무 DB(mirae) 의 JDBC 주소. 계정은 Spring 설정(username)으로 따로 지정한다. */
    public String jdbcUrl() {
        return "jdbc:postgresql://127.0.0.1:" + postgres.getPort() + "/" + MiraeDatabaseBootstrap.DATABASE;
    }

    /**
     * 마이그레이션 계정(mirae_owner)으로 업무 DB 에 붙는 DataSource.
     * 테스트에서 "스키마 소유자만 할 수 있는 일"(테이블 생성·Flyway 이력 조회)을 검증할 때 쓴다.
     */
    public DataSource ownerDataSource() {
        return postgres.getDatabase(MiraeDatabaseBootstrap.OWNER_USER, MiraeDatabaseBootstrap.DATABASE);
    }
}
