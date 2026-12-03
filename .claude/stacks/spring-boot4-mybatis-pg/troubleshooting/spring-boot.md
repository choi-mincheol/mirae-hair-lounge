# 스택 함정 — Spring Boot 4 · 설정

> 스택 공통 지식 (프로젝트 무관). 형식·추가 규칙: [README.md](README.md)

### S-001 설정 키를 바꿨는데 효과가 없다 (오류도 없음)
- **증상**: `server.servlet.encoding.*` 를 설정했는데 JSON 응답에 `charset=UTF-8` 이 없고 한글이 깨짐
- **원인**: Boot 4 에서 키가 `spring.servlet.encoding.*` 로 이동. **잘못된 키는 기동 오류 없이 무시**된다
- **해결**: 새 키 사용. 중요한 설정은 "효과"(응답 헤더 등)를 확인하는 테스트로 고정한다
- **참고**: error dispatch(`/error`) 응답에는 인코딩 필터가 다시 적용되지 않음 → 오류 컨트롤러에서 `application/problem+json;charset=UTF-8` 직접 지정

### S-002 의존성을 넣었는데 자동 설정이 동작하지 않는다
- **증상**: `flyway-core` 만 넣었더니 마이그레이션이 실행되지 않음 (오류 없음)
- **원인**: Boot 4 는 자동 설정이 기술별 모듈로 분리 — `spring-boot-starter-flyway` 가 있어야 동작
- **해결**: 기술별 `spring-boot-starter-*` 사용 (Redis: `spring-boot-starter-data-redis`). 테스트 슬라이스도 `*-test` 스타터(`spring-boot-starter-webmvc-test`, `spring-boot-starter-data-redis-test` 등)

### S-003 테스트 어노테이션·클래스를 찾을 수 없다 (컴파일 오류)
- **원인**: Boot 4 패키지 이동
  - `@WebMvcTest`·`@AutoConfigureMockMvc` → `org.springframework.boot.webmvc.test.autoconfigure`
  - `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`
  - `ErrorController` → `org.springframework.boot.webmvc.error`
  - `@MockBean` 대신 `@MockitoBean` (`org.springframework.test.context.bean.override.mockito`)

### S-004 JSON 라이브러리가 두 벌 / Jackson 클래스를 못 찾음
- **원인**: Boot 4 는 **Jackson 3 (`tools.jackson.*`)**. Jackson 2(`com.fasterxml.jackson`)에 묶인 라이브러리를 넣으면 두 세대가 섞인다
- **해결**: 의존성 선택 시 Jackson 세대 확인 (예: JWT 는 jjwt 대신 `spring-security-oauth2-jose` — Boot 관리 버전). 테스트에서 JSON 값 추출은 `com.jayway.jsonpath.JsonPath`

### S-005 외부 `.env`(KEY=VALUE) 파일의 한글 값이 깨진다
- **원인**: `spring.config.import` 로 읽는 `.properties` 는 ISO-8859-1
- **해결**: `optional:file:/경로/app.env[.properties][encoding=utf-8]` — 확장자 힌트와 인코딩 힌트 모두. 인코딩이 빠지면 깨진다는 것도 테스트로 고정
- **참고**: 확장자 힌트(`[.properties]`)로 IDE 설정 없이 저장소 밖 비밀 파일을 설정으로 읽을 수 있다

### S-006 빈 생성 실패: `No default constructor found` / `NoSuchMethodException: …<init>()`
- **증상**: `@SpringBootTest` 전부 `Failed to load ApplicationContext` (수십 건 동시 실패)
- **원인**: `@Component` 에 **생성자가 2개 이상**(운영용 + 테스트용) → Spring 이 고르지 못함
- **해결**: 운영용 생성자에 `@Autowired`, 테스트용은 package-private
- **진단 요령**: 대량 실패 시 `build/test-results/test/TEST-*.xml` 의 `Caused by:` 를 정렬해 맨 안쪽 원인 하나를 찾는다

### S-007 `SecurityFilterChain` 을 정의했더니 기본 동작이 통째로 바뀜
- **원인**: 사용자 정의 체인이 있으면 Boot 기본 체인이 빠진다 (헤더만 바꾸려 해도)
- **해결**: 필요한 설정(인증·헤더·CSRF·예외 처리)을 모두 직접 선언하고, 바뀌지 않아야 할 동작은 테스트로 고정
- **참고**: Boot 기본 계정을 없애려면 `UserDetailsServiceAutoConfiguration` 제외. `PasswordEncoder` 빈이 있으면 기본 계정 비밀번호를 접두어 없이 넘겨 `DelegatingPasswordEncoder` 가 거부한다
