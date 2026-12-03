# 스택 함정 — MyBatis · PostgreSQL

> 스택 공통 지식 (프로젝트 무관). 형식·추가 규칙: [README.md](README.md)

### S-010 Mapper XML 을 못 찾는다 / 일부만 로드된다
- **원인**: `mybatis.mapper-locations: classpath:` 는 첫 클래스패스 위치만 검색 — 테스트 리소스에 같은 폴더가 생기면 main XML 을 조용히 놓침
- **해결**: `classpath*:mapper/**/*.xml`

### S-011 `current transaction is aborted, commands ignored until end of transaction block` (SQLSTATE 25P02)
- **원인**: PostgreSQL 은 트랜잭션 안에서 SQL 하나가 실패하면 롤백 전까지 이후 SQL 을 모두 거부
- **해결**: 롤백 기반 DB 테스트에서 "실패를 기대하는 SQL" 은 테스트당 하나. 업무 코드에서 실패할 수 있는 부가 작업(로그 기록 등)은 별도 트랜잭션(`REQUIRES_NEW`) → S-030
  - 한 테스트에서 제약 여러 개를 확인하려면 실패할 SQL 을 **세이브포인트** 안에서: `TransactionTemplate` + `PROPAGATION_NESTED` 로 실행하고 `DataAccessException` 의 SQLState 를 돌려주는 도우미 — 실패해도 세이브포인트까지만 롤백돼 테스트 트랜잭션을 계속 쓴다
  - 업무 코드에서 유일 제약 위반(`DuplicateKeyException`)을 잡은 뒤 "어느 값이 겹쳤나" 를 **다시 조회해 확인할 수 없다** (같은 트랜잭션이 이미 실패 상태). 원인 메시지(`getMostSpecificCause().getMessage()`)의 제약 이름으로 구분한다

### S-012 `<if test="cond.role != null">` 이 기대대로 동작하지 않음 (record 파라미터)
- **원인**: record 에는 getter(`getRole()`)가 없어 OGNL 속성 접근이 보장되지 않음
- **해결**: test 식에서는 **접근자 메서드 호출** `cond.role() != null`, `sort.column().name() == 'X'`. `#{cond.role}` 바인딩은 그대로 동작

### S-013 record 의 계산 메서드(`#{page.offset}`)를 바인딩
- **원인**: record 컴포넌트가 아닌 메서드는 속성으로 인식되지 않을 수 있음
- **해결**: Mapper 메서드 인자로 `@Param("limit")`, `@Param("offset")` 을 따로 넘긴다

### S-014 `@MybatisTest` 가 H2 로 바꾸려 하거나 DB 연결 실패
- **해결**: `@AutoConfigureTestDatabase(replace = NONE)` + 실제 PostgreSQL(예: zonky embedded-postgres). Flyway 자동 설정은 슬라이스 테스트에도 포함됨
- **참고**: zonky 기본 바이너리는 PostgreSQL 14 → `embedded-postgres-binaries-bom` 으로 운영 버전에 맞추고, Apple Silicon 은 `darwin-arm64v8` 바이너리 추가

### S-015 앱 계정에 새 테이블 권한이 없다
- **원인**: `ALTER DEFAULT PRIVILEGES` 는 **그 문장을 실행한 계정이 이후 만드는 객체**에만 적용
- **해결**: 마이그레이션은 기본 권한을 설정한 소유 계정으로 실행. 로그 테이블은 `REVOKE UPDATE, DELETE … FROM 앱계정` (위변조 방지)

### S-016 `@AfterEach` 에서 정리하다가 멈춘다 (잠금 대기)
- **원인**: JUnit `@AfterEach` 가 Spring 테스트 트랜잭션 롤백보다 **먼저** 실행 → 다른 커넥션이 잠금 대기
- **해결**: 테이블 수준 정리는 `@AfterAll`, 행 데이터는 롤백에 맡긴다

### S-017 정렬 컬럼을 `${}` 로 넣고 싶다
- **원인**: 정렬 컬럼은 `#{}` 바인딩 불가 → `${}` 를 쓰면 SQL Injection
- **해결**: 허용 목록 enum 으로만 변환하고 XML 에서 `<choose><when test="sort.column().name() == 'X'">x_col</when>…` 로 컬럼명을 고른다. 같은 값 정렬 고정용 `, pk ASC`, NULL 위치 명시(`NULLS LAST`)

### S-018 검색어의 `%`·`_` 가 와일드카드로 동작
- **해결**: 서비스에서 `\ % _` 이스케이프 + `ILIKE '%' || #{kw} || '%' ESCAPE '\'`

### S-019 "최소 N개" 같은 불변 조건이 동시 요청에서 깨진다
- **원인**: 행 잠금 없이 세고 판단하면 두 트랜잭션이 동시에 통과
- **해결**: `SELECT … WHERE 조건 ORDER BY pk FOR UPDATE` 로 잠근 뒤 판단 (항상 같은 순서로 잠가 교착 방지, READ COMMITTED 에서 대기 후 재평가)

### S-043 같은 트랜잭션에서 `UPDATE … RETURNING` 채번을 두 번 불렀더니 같은 번호가 나온다
- **증상**: `<select>` 로 만든 채번(`UPDATE seq SET n = n + 1 … RETURNING n`)이 첫 호출은 1, 두 번째 호출도 1 — DB 값도 1에서 멈춤
- **원인**: MyBatis 1차 캐시(로컬 캐시, 기본 SESSION 범위). 같은 SqlSession(= Spring 트랜잭션) 안에서 같은 `<select>` 를 같은 파라미터로 부르면 SQL 을 실행하지 않고 캐시 결과를 돌려준다
- **해결**: 그 `<select>` 에 `flushCache="true" useCache="false"` — 실행 전에 캐시를 비워 매번 SQL 을 실행한다. 테스트로 "한 트랜잭션에서 연속 호출 시 1, 2, 3" 을 확인한다 (속성을 빼면 실패하는지도)
