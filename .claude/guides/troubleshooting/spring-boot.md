# 문제 해결 — Spring Boot 4 · 설정

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-001 설정 키를 바꿨는데 효과가 없다 (오류도 없음)
- **증상**: `server.servlet.encoding.*` 로 설정했는데 JSON 응답에 `charset=UTF-8` 이 없고, API 오류의 한글이 브라우저에서 깨짐
- **원인**: Spring Boot 4 에서 키가 `spring.servlet.encoding.*` 로 이동. **잘못된 키는 기동 오류 없이 무시**된다
- **해결**: 새 키 사용. 중요한 설정은 "효과"를 확인하는 테스트로 고정
- **재발 방지**: `MiraeApplicationTests#jsonResponseDeclaresUtf8Charset`
- **출처**: T00-03

### TS-002 의존성을 넣었는데 자동 설정이 동작하지 않는다
- **증상**: `flyway-core` 를 넣었는데 마이그레이션이 실행되지 않음 (오류 없음)
- **원인**: Boot 4 는 자동 설정이 기술별 모듈로 분리 — `spring-boot-starter-flyway` 가 있어야 동작
- **해결**: 해당 기술의 `spring-boot-starter-*` 를 쓴다 (Redis: `spring-boot-starter-data-redis`, 테스트 슬라이스도 `*-test` 스타터)
- **출처**: T00-04, T00-05

### TS-003 테스트 어노테이션·클래스를 찾을 수 없다 (컴파일 오류)
- **원인**: Boot 4 에서 패키지 이동. `@AutoConfigureMockMvc`·`@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`, `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`, `ErrorController` → `org.springframework.boot.webmvc.error`, `@MockBean` 대신 `@MockitoBean`
- **해결**: 기존 테스트의 import 를 본보기로 쓴다
- **출처**: T00-02, T00-03

### TS-004 JSON 라이브러리가 두 벌 / Jackson 클래스를 못 찾음
- **원인**: Boot 4 는 **Jackson 3 (`tools.jackson.*`)**. Jackson 2(`com.fasterxml.jackson`)에 묶인 라이브러리를 넣으면 두 세대가 섞인다
- **해결**: 의존성 선택 시 Jackson 세대 확인 (jjwt 대신 `spring-security-oauth2-jose` 를 택한 이유). 테스트에서 JSON 값 추출은 `com.jayway.jsonpath.JsonPath`
- **출처**: T01-02, T02-02

### TS-005 `mirae.env` 의 한글 값이 깨진다
- **원인**: Spring 은 `.properties` 를 ISO-8859-1 로 읽음
- **해결**: `spring.config.import: optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]` — 인코딩 힌트 필수
- **재발 방지**: `EnvFileEncodingTest`
- **출처**: T01-07

### TS-006 빈 생성 실패: `No default constructor found` / `NoSuchMethodException: …<init>()`
- **증상**: `@SpringBootTest` 가 전부 `Failed to load ApplicationContext` (수십 건 동시 실패), 원인 체인에 위 메시지
- **원인**: `@Component` 클래스에 **생성자가 2개 이상**(예: 운영용 + 테스트용) → Spring 이 쓸 생성자를 고르지 못함
- **해결**: 운영용 생성자에 `@Autowired`. 테스트용은 package-private 으로
- **진단 요령**: 대량 실패 시 `build/test-results/test/TEST-*.xml` 에서 `Caused by:` 를 정렬해 맨 안쪽 원인 하나를 찾는다
- **출처**: T02-02 (`TemporaryPasswordGenerator`)
