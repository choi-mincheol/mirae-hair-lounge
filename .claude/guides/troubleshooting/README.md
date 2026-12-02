# 문제 해결 모음 (Troubleshooting)

> **주 독자: 이 저장소에서 코드를 작성하는 AI.** 빌드·테스트·실행이 예상과 다르게 실패하면 **원인을 추측하기 전에 먼저 여기서 검색**한다.
> 검색 요령: 오류 메시지의 핵심 단어(예: `NoSuchMethodException`, `25P02`, `403`, `charset`)나 증상(예: "한글 깨짐", "권한 없음")으로
> `grep -rn "검색어" .claude/guides/troubleshooting/` — 다른 지침에 적힌 `TS-0XX` 번호도 같은 방법으로 찾는다.

## 분야별 파일
| 분야 | 항목 |
|---|---|
| [Spring Boot 4 · 설정](spring-boot.md) | TS-001 ~ TS-006 |
| [MyBatis · PostgreSQL](mybatis-db.md) | TS-010 ~ TS-016 |
| [Spring Security · 인증 · CSRF](security-auth.md) | TS-020 ~ TS-027 |
| [트랜잭션 · 업무 로직](transaction.md) | TS-030 ~ TS-031 |
| [테스트 작성](testing.md) | TS-032 ~ TS-041 |
| [화면 · Thymeleaf · JS](ui.md) | TS-050 ~ TS-052 |
| [Redis](redis.md) | TS-060 ~ TS-062 |
| [개발 환경 · 운영](env-ops.md) | TS-070 ~ TS-073 |

## 전체 항목 (제목으로 훑어보기)

**[Spring Boot 4 · 설정](spring-boot.md)**
- TS-001 설정 키를 바꿨는데 효과가 없다 (오류도 없음)
- TS-002 의존성을 넣었는데 자동 설정이 동작하지 않는다
- TS-003 테스트 어노테이션·클래스를 찾을 수 없다 (컴파일 오류)
- TS-004 JSON 라이브러리가 두 벌 / Jackson 클래스를 못 찾음
- TS-005 `mirae.env` 의 한글 값이 깨진다
- TS-006 빈 생성 실패: `No default constructor found` / `NoSuchMethodException: …<init>()`

**[MyBatis · PostgreSQL](mybatis-db.md)**
- TS-010 Mapper XML 을 못 찾는다 / 일부만 로드된다
- TS-011 `current transaction is aborted, commands ignored until end of transaction block` (SQLSTATE 25P02)
- TS-012 `<if test="cond.role != null">` 이 기대대로 동작하지 않음 (record 파라미터)
- TS-013 `#{page.offset}` 처럼 record 의 계산 메서드를 바인딩
- TS-014 `@MybatisTest` 가 H2 로 바꾸려 하거나 DB 연결 실패
- TS-015 앱 계정에 새 테이블 권한이 없다
- TS-016 `@AfterEach` 에서 DROP/정리하다가 멈춘다 (잠금 대기)

**[Spring Security · 인증 · CSRF](security-auth.md)**
- TS-020 화면에서 입력 실수를 했는데 로그인 화면으로 튕긴다
- TS-021 MockMvc 테스트는 통과하는데 실제 브라우저에서 CSRF 403
- TS-022 로그인 후 변경 요청(비밀번호 변경·로그아웃 등)이 전부 403 "권한 없음"
- TS-023 응답에 넣은 쿠키 하나가 사라진다
- TS-024 오류 페이지 대신 빈 401 / 미인증 사용자의 404 가 401 로 나온다
- TS-025 `SecurityFilterChain` 을 정의했더니 기본 로그인·인증이 통째로 바뀜
- TS-026 로그아웃 처리에서 누가 로그아웃하는지 모른다
- TS-027 역할을 바꿨는데 그 사용자가 계속 이전 권한으로 동작

**[트랜잭션 · 업무 로직](transaction.md)**
- TS-030 실패 횟수·실패 기록이 저장되지 않는다
- TS-031 Mock 테스트에서 생성된 ID 가 null (NullPointerException)

**[테스트 작성](testing.md)**
- TS-032 테스트를 정말 돌렸는지 / 테스트가 정말 검증하는지 모르겠다
- TS-033 Mapper·통합 테스트가 다른 테스트의 데이터 때문에 결과가 달라진다
- TS-034 등록 일시 정렬 테스트가 우연히 통과/실패
- TS-035 테스트 후 Redis 15번 DB 에 키가 남는다
- TS-036 로그인 통합 테스트가 갑자기 401 (요청 한도)
- TS-037 "만료된 토큰" 상황을 15분 기다리지 않고 재현
- TS-038 테스트 실행이 수십 분 걸린다
- TS-039 Redis 가 꺼져 있을 때 health 테스트가 "expected 200 but was 503" 으로만 실패
- TS-040 테스트 단언이 너무 넓어 엉뚱한 필드에 걸림
- TS-041 렌더링 HTML 비교 테스트가 속성 순서 때문에 실패

**[화면 · Thymeleaf · JS](ui.md)**
- TS-050 Thymeleaf 주석이 브라우저 소스에 보인다 / 주석이 일찍 닫힌다
- TS-051 인라인 스크립트·스타일·`onclick` 을 썼더니 빌드 실패
- TS-052 화면 컨트롤러에서 BusinessException 이 나면 500 페이지

**[Redis](redis.md)**
- TS-060 카운터에 TTL 이 안 붙어 영구히 남는다
- TS-061 같은 Refresh Token 으로 두 요청이 모두 재발급에 성공
- TS-062 Redis 값이 이상한 바이트로 저장된다

**[개발 환경 · 운영](env-ops.md)**
- TS-070 서버를 다시 띄우려는데 DB 포트가 사용 중
- TS-071 AI 가 서버를 직접 띄워 확인하려 함
- TS-072 커밋에 비밀 값이 섞일 위험
- TS-073 개발·테스트 DB 정렬 로케일이 운영과 다를 수 있다

## 항목 추가 형식

```markdown
### TS-0XX 한 줄 증상 (오류 메시지 핵심 단어 포함)
- **증상**: 무엇이 어떻게 보였나 (메시지 원문 일부)
- **원인**: 확인된 원인 (추측 금지 — 재현·로그로 확인한 것만)
- **해결**: 적용한 해결 (파일·설정 이름)
- **재발 방지**: 이를 잡는 테스트·규칙 (없으면 생략)
- **출처**: TaskID
```
- 번호는 분야 구간 안에서 다음 번호. 분야가 없으면 새 구간을 목차에 추가
- 작업 기록(`docs/tasks/`)의 `failures` 와 겹쳐도 된다 — 작업 기록은 이력, 이 문서는 검색용
- 항목을 추가하면 위 "전체 항목" 목록에도 한 줄 추가한다
