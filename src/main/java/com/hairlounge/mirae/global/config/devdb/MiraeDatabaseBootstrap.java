package com.hairlounge.mirae.global.config.devdb;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * embedded PostgreSQL 에 운영과 같은 DB 계정·데이터베이스를 만드는 준비 작업. (T00-04)
 *
 * <p>운영 PC 에서는 설치 시 사람이 직접 수행하는 작업(docs/06-local-pc-operation.md 2.1)을,
 * 로컬 개발 실행({@link LocalDevDatabaseStarter})과 테스트(EmbeddedPostgresTestDatabase)에서는 이 클래스가 자동으로 수행한다.
 * → 개발·테스트도 운영과 같은 "계정 분리" 상태에서 돌아간다.</p>
 *
 * <p>운영 jar 에도 포함되지만 JDBC 표준 API 만 쓰고, 개발 DB 를 띄울 때만 호출되므로 운영에서는 실행되지 않는다.</p>
 *
 * <ul>
 *   <li>{@code mirae_owner}: 스키마 소유자, Flyway 마이그레이션 전용 (DDL)</li>
 *   <li>{@code mirae_app}: 애플리케이션 실행 계정 (DML 만, 권한은 V1 마이그레이션이 부여)</li>
 *   <li>{@code mirae} 데이터베이스: {@code mirae_owner} 소유</li>
 * </ul>
 *
 * <p>비밀번호를 설정하지 않는 이유: embedded PostgreSQL 은 initdb 를 {@code trust} 인증으로 초기화해
 * 루프백 접속의 비밀번호를 검사하지 않는다. 비밀번호를 만들어도 검증되지 않으므로 만들지 않는다.
 * (운영은 실제 PostgreSQL + scram-sha-256 인증, T08-03)</p>
 *
 * <p>여러 번 실행해도 안전하다(이미 있으면 건너뜀). 로컬 개발 DB 는 재기동할 때마다 이 작업이 다시 호출된다.</p>
 */
public final class MiraeDatabaseBootstrap {

    /** 마이그레이션(스키마 소유) 계정 — application-local.yml 의 spring.flyway.user 와 같아야 한다 */
    public static final String OWNER_USER = "mirae_owner";
    /** 애플리케이션 실행 계정 — application-local.yml 의 spring.datasource.username 과 같아야 한다 */
    public static final String APP_USER = "mirae_app";
    /** 업무 데이터베이스 이름 */
    public static final String DATABASE = "mirae";

    private MiraeDatabaseBootstrap() {
    }

    /**
     * 계정과 데이터베이스를 준비한다.
     *
     * @param superuserDataSource embedded PostgreSQL 의 superuser({@code postgres}) 접속
     */
    public static void prepare(DataSource superuserDataSource) {
        // CREATE DATABASE 는 트랜잭션 안에서 실행할 수 없으므로 autocommit(JDBC 기본값) 상태로 실행한다.
        try (Connection connection = superuserDataSource.getConnection()) {
            createRoleIfAbsent(connection, OWNER_USER);
            createRoleIfAbsent(connection, APP_USER);
            if (!exists(connection, "SELECT 1 FROM pg_database WHERE datname = ?", DATABASE)) {
                execute(connection, "CREATE DATABASE " + DATABASE + " OWNER " + OWNER_USER + " ENCODING 'UTF8'");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("embedded PostgreSQL 계정/DB 준비 실패", e);
        }
    }

    /** 로그인 가능한 일반 계정을 만든다. superuser·DB 생성·역할 생성 권한은 주지 않는다. (최소 권한) */
    private static void createRoleIfAbsent(Connection connection, String role) throws SQLException {
        if (!exists(connection, "SELECT 1 FROM pg_roles WHERE rolname = ?", role)) {
            execute(connection, "CREATE ROLE " + role + " LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE");
        }
    }

    private static boolean exists(Connection connection, String sql, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    /**
     * DDL 을 실행한다.
     * DDL 의 이름(계정명, DB명)은 바인딩 변수(?)를 쓸 수 없어 문자열로 이어 붙이지만,
     * 위의 고정 상수만 사용하고 외부 입력은 절대 넣지 않는다. (SQL Injection 여지 없음)
     */
    private static void execute(Connection connection, String ddl) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(ddl);
        }
    }
}
