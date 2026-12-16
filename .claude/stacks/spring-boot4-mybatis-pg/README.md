# 스택 팩 — Spring Boot 4 · MyBatis · PostgreSQL · Spring Security(세션 쿠키 또는 JWT 쿠키) · Redis(선택) · Thymeleaf

> 이 스택을 쓰는 프로젝트에 **폴더째 복사**해서 쓰는 지식 묶음. 특정 프로젝트 내용(이름·파일·업무)은 넣지 않는다.

| 파일 | 내용 | 언제 읽나 |
|---|---|---|
| [patterns.md](patterns.md) | 스택 공통 설계·구현 패턴 (오류 응답, 목록·정렬, 인증·CSRF, 트랜잭션, 화면, 테스트 계층) | 이 스택에서 새 기능을 설계할 때, 프로젝트 지침이 아직 없는 영역 |
| [troubleshooting/](troubleshooting/README.md) | 스택 공통 함정 `S-0XX` | 빌드·테스트·실행이 예상과 다르게 실패할 때 (먼저 검색) |
| [tools/HarnessDocsTest.java](tools/HarnessDocsTest.java) | **하네스 문서 검사 테스트 원본** (JUnit 5 + AssertJ, 프로젝트 값 없음) — 지침이 코드와 어긋나면 빌드 실패 | 새 프로젝트 도입 시 복사 (아래) |

## 하네스 문서 검사 테스트 도입
1. `tools/HarnessDocsTest.java` 를 프로젝트 테스트 폴더(예: `src/test/java/{기본 패키지}/config/`)에 복사하고 **첫 줄 패키지 선언만** 바꾼다
2. `.claude/project/harness-check.properties` 를 만든다 — 키: `generic.dirs`(범용·스택 층), `generic.forbidden`(그 층의 금지어 정규식: 프로젝트 이름·패키지·Task ID 형식 등), `refs.dirs`(코드 참조 검사 문서), `refs.external`(외부 라이브러리 클래스명), `docs.extra`, `autoload.max-lines`. 파일이 없으면 기본값으로 동작하고 금지어 검사만 빠진다
3. 개인 정보(이메일 등)는 금지어에도 적지 않는다 — 설정 파일도 커밋된다
4. 프로젝트 쪽 테스트를 고쳤으면 이 원본에도 그대로 복사한다 (두 파일이 다르면 테스트 7번이 실패)
5. 문서만 고친 뒤 이 테스트를 돌릴 때는 `--rerun` 또는 `clean` (S-041)

**전제 버전**: Java 25, Spring Boot 4.1.x, Spring Security 7.x, MyBatis Spring Boot 4.x, PostgreSQL 18, Jackson 3, Redis 8 (Lettuce). 버전이 다르면 항목별로 적용 여부를 확인한다.

**프로젝트와의 관계**: 프로젝트 지침(`project/`)이 이 팩보다 우선한다. 프로젝트는 이 팩의 패턴을 실제 클래스·본보기 파일로 구체화하고, 함정의 출처·재발 방지 테스트를 자기 `project/troubleshooting/` 에 번호로 연결한다.
