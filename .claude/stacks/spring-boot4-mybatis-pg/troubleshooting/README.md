# 스택 함정 모음 — Spring Boot 4 · MyBatis · PostgreSQL · Spring Security · Redis · Thymeleaf

> **같은 스택이면 어느 프로젝트에나 해당하는 함정.** 프로젝트 이름·파일·Task 를 넣지 않는다 (프로젝트별 출처·재발 방지 테스트는 각 프로젝트의 `project/troubleshooting/` 에서 이 번호로 연결).
> 실패하면 원인을 추측하기 전에 검색: `grep -rn "핵심 단어" .claude/stacks/ .claude/project/troubleshooting/`

## 분야별 파일
| 분야 | 항목 |
|---|---|
| [Spring Boot 4 · 설정](spring-boot.md) | S-001 ~ S-007 |
| [MyBatis · PostgreSQL](mybatis-postgres.md) | S-010 ~ S-019, S-043 |
| [Spring Security · 인증 · CSRF · 웹](security-web.md) | S-020 ~ S-029, S-042, S-045, S-046 |
| [트랜잭션 · 업무 로직](transaction.md) | S-030 ~ S-032 |
| [테스트 작성](testing.md) | S-033 ~ S-041, S-044 |
| [Thymeleaf · JS · CSP](thymeleaf-js.md) | S-050 ~ S-053 |
| [Redis](redis.md) | S-060 ~ S-063 |
| [개발 환경](dev-env.md) | S-070 ~ S-072 |

## 전체 항목

**[Spring Boot 4 · 설정](spring-boot.md)**
- S-001 설정 키를 바꿨는데 효과가 없다 (오류도 없음)
- S-002 의존성을 넣었는데 자동 설정이 동작하지 않는다
- S-003 테스트 어노테이션·클래스를 찾을 수 없다 (컴파일 오류)
- S-004 JSON 라이브러리가 두 벌 / Jackson 클래스를 못 찾음
- S-005 외부 `.env`(KEY=VALUE) 파일의 한글 값이 깨진다
- S-006 빈 생성 실패: `No default constructor found` / `NoSuchMethodException: …<init>()`
- S-007 `SecurityFilterChain` 을 정의했더니 기본 동작이 통째로 바뀜

**[MyBatis · PostgreSQL](mybatis-postgres.md)**
- S-010 Mapper XML 을 못 찾는다 / 일부만 로드된다
- S-011 `current transaction is aborted, commands ignored until end of transaction block` (SQLSTATE 25P02)
- S-012 `<if test="cond.role != null">` 이 기대대로 동작하지 않음 (record 파라미터)
- S-013 record 의 계산 메서드(`#{page.offset}`)를 바인딩
- S-014 `@MybatisTest` 가 H2 로 바꾸려 하거나 DB 연결 실패
- S-015 앱 계정에 새 테이블 권한이 없다
- S-016 `@AfterEach` 에서 정리하다가 멈춘다 (잠금 대기)
- S-017 정렬 컬럼을 `${}` 로 넣고 싶다
- S-018 검색어의 `%`·`_` 가 와일드카드로 동작
- S-019 "최소 N개" 같은 불변 조건이 동시 요청에서 깨진다
- S-043 같은 트랜잭션에서 `UPDATE … RETURNING` 채번을 두 번 불렀더니 같은 번호가 나온다

**[Spring Security · 인증 · CSRF · 웹](security-web.md)**
- S-020 화면에서 입력 실수를 했는데 로그인 화면으로 튕긴다
- S-021 MockMvc 테스트는 통과하는데 실제 브라우저에서 CSRF 403
- S-022 로그인 후 변경 요청이 전부 403 (화면을 연 직후엔 성공)
- S-023 응답에 넣은 쿠키 하나가 사라진다
- S-024 오류 페이지 대신 빈 401 / 미인증 404 가 401 로
- S-025 로그아웃 처리에서 누가 로그아웃하는지 모른다
- S-026 권한을 바꿨는데 그 사용자가 이전 권한으로 동작
- S-027 같은 Refresh Token 으로 두 요청이 모두 재발급 / 다중 탭이 탈취로 오인
- S-028 JWT 디코더 검증기를 바꿨더니 만료 검사가 빠짐
- S-029 Spring Security 6+ 에서 쿠키 값을 그대로 헤더에 보냈더니 CSRF 실패
- S-042 권한 없는 사용자가 403 대신 400(입력 검증 오류)을 받는다 (`@PreAuthorize` 만 있는 변경 API)
- S-045 세션 쿠키 이름·HttpOnly·SameSite 설정(`server.servlet.session.cookie.*`)이 MockMvc 테스트에서 적용되지 않는다 (Spring Session)
- S-046 조작한 세션 쿠키 하나로 500 오류 (Spring Session JDBC + PostgreSQL, `invalid byte sequence for encoding "UTF8": 0x00`)

**[트랜잭션 · 업무 로직](transaction.md)**
- S-030 실패 횟수·실패 기록이 저장되지 않는다
- S-031 Mock 테스트에서 생성된 ID 가 null (NullPointerException)
- S-032 계정 존재 여부가 응답 시간으로 새어 나간다

**[테스트 작성](testing.md)**
- S-033 Mapper·통합 테스트가 다른 테스트의 데이터 때문에 결과가 달라진다
- S-034 등록 일시 정렬 테스트가 우연히 통과/실패
- S-035 테스트 후 Redis 테스트 DB 에 키가 남는다
- S-036 "만료된 토큰" 상황을 기다리지 않고 재현
- S-037 테스트 실행이 수십 분 걸린다 (macOS)
- S-038 테스트 단언이 너무 넓어 엉뚱한 곳에 걸림
- S-039 렌더링 HTML 비교 테스트가 속성 순서 때문에 실패
- S-040 외부 서비스(Redis 등)가 꺼져 있을 때 테스트가 엉뚱한 메시지로 실패
- S-041 문서·저장소 파일을 읽는 테스트가 파일을 고쳐도 다시 돌지 않는다 (UP-TO-DATE)
- S-044 "응답에 이 필드가 없다" 테스트가 필드가 null 로 나가도 통과한다
- S-073 지침의 `클래스.메서드` 표기를 하네스 문서 테스트가 "메서드 없음" 으로 막는다 (record 구성요소)

**[Thymeleaf · JS · CSP](thymeleaf-js.md)**
- S-050 Thymeleaf 주석이 브라우저 소스에 보인다 / 주석이 일찍 닫힌다
- S-051 CSP 를 걸었더니 화면 동작이 막힌다
- S-052 화면 컨트롤러에서 업무 예외가 나면 500 페이지
- S-053 모달 UI 를 라이브러리 없이 (CSP 준수)

**[Redis](redis.md)**
- S-060 카운터에 TTL 이 안 붙어 영구히 남는다
- S-061 Redis 값이 이상한 바이트로 저장된다
- S-062 Redis 가 꺼져 있어도 앱이 뜨고 원인을 모른다
- S-063 여러 키를 한 번에 바꿔야 한다 (경쟁 상태)

**[개발 환경](dev-env.md)**
- S-070 서버를 다시 띄우려는데 DB 포트가 사용 중
- S-071 개발·테스트 DB 정렬 순서가 운영과 다르다
- S-072 embedded DB 를 IDE 실행에는 쓰고 운영 jar 에서는 빼고 싶다

## 항목 추가 형식
```markdown
### S-0XX 한 줄 증상 (오류 메시지 핵심 단어 포함)
- **증상**: 무엇이 어떻게 보였나
- **원인**: 확인된 원인 (재현·로그로 확인한 것만)
- **해결**: 일반화한 해결 (특정 프로젝트 클래스명 대신 역할로 표현)
- **참고**: (선택) 관련 설정·주의점
```
- 번호는 분야 구간(00·10·20·30·…) 안에서 다음 번호. 추가하면 위 "전체 항목" 에도 한 줄
- 이 스택에만 해당하지만 특정 프로젝트와 무관한 것만 여기에. 프로젝트 고유 함정은 `project/troubleshooting/`
