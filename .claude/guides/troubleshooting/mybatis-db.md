# 문제 해결 — MyBatis · PostgreSQL

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-010 Mapper XML 을 못 찾는다 / 일부만 로드된다
- **원인**: `mapper-locations: classpath:` 는 첫 클래스패스 위치만 검색 — 테스트 리소스에 같은 폴더가 생기면 main XML 을 조용히 놓침
- **해결**: `classpath*:mapper/**/*.xml` (CLAUDE.md 5.3)
- **출처**: T01-01

### TS-011 `current transaction is aborted, commands ignored until end of transaction block` (SQLSTATE 25P02)
- **원인**: PostgreSQL 은 트랜잭션 안에서 SQL 하나가 실패하면 이후 SQL 을 모두 거부
- **해결**: 롤백 기반 DB 테스트에서 "실패를 기대하는 SQL" 은 테스트당 하나. 업무 코드에서 실패할 수 있는 부가 작업(기록 등)은 별도 트랜잭션(`REQUIRES_NEW`)으로 → TS-030
- **출처**: T01-01, T01-08

### TS-012 `<if test="cond.role != null">` 이 기대대로 동작하지 않음 (record 파라미터)
- **원인**: record 에는 getter(`getRole()`)가 없어 OGNL 속성 접근이 보장되지 않음
- **해결**: test 식에서는 **접근자 메서드 호출** `cond.role() != null`, `sort.column().name() == 'LOGIN_ID'`. `#{cond.role}` 바인딩은 그대로 동작
- **출처**: T02-01

### TS-013 `#{page.offset}` 처럼 record 의 계산 메서드를 바인딩
- **원인**: record 컴포넌트가 아닌 메서드는 속성으로 인식되지 않을 수 있음
- **해결**: Mapper 메서드 인자로 `@Param("limit") int`, `@Param("offset") long` 을 따로 넘긴다
- **출처**: T02-01

### TS-014 `@MybatisTest` 가 H2 로 바꾸려 하거나 DB 연결 실패
- **해결**: `@AutoConfigureTestDatabase(replace = NONE)` + `@UseEmbeddedPostgres` (본보기: `support/db/MybatisMapperTest`)
- **출처**: T00-04

### TS-015 앱 계정에 새 테이블 권한이 없다
- **원인**: `ALTER DEFAULT PRIVILEGES` 는 **그 문장을 실행한 계정이 이후 만드는 객체**에만 적용
- **해결**: 마이그레이션은 V1 과 같은 소유 계정(`mirae_owner`, Flyway)으로 실행. 로그 테이블은 `REVOKE UPDATE, DELETE`
- **출처**: T00-04, T01-01

### TS-016 `@AfterEach` 에서 DROP/정리하다가 멈춘다 (잠금 대기)
- **원인**: JUnit 의 `@AfterEach` 가 Spring 테스트 트랜잭션 롤백보다 **먼저** 실행 → 다른 커넥션이 잠금 대기
- **해결**: 테이블 수준 정리는 `@AfterAll`, 행 데이터는 트랜잭션 롤백에 맡긴다
- **출처**: T00-04
