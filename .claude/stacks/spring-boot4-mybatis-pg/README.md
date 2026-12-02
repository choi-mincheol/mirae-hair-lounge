# 스택 팩 — Spring Boot 4 · MyBatis · PostgreSQL · Spring Security(JWT 쿠키) · Redis · Thymeleaf

> 이 스택을 쓰는 프로젝트에 **폴더째 복사**해서 쓰는 지식 묶음. 특정 프로젝트 내용(이름·파일·업무)은 넣지 않는다.

| 파일 | 내용 | 언제 읽나 |
|---|---|---|
| [patterns.md](patterns.md) | 스택 공통 설계·구현 패턴 (오류 응답, 목록·정렬, 인증·CSRF, 트랜잭션, 화면, 테스트 계층) | 이 스택에서 새 기능을 설계할 때, 프로젝트 지침이 아직 없는 영역 |
| [troubleshooting/](troubleshooting/README.md) | 스택 공통 함정 `S-0XX` | 빌드·테스트·실행이 예상과 다르게 실패할 때 (먼저 검색) |

**전제 버전**: Java 25, Spring Boot 4.1.x, Spring Security 7.x, MyBatis Spring Boot 4.x, PostgreSQL 18, Jackson 3, Redis 8 (Lettuce). 버전이 다르면 항목별로 적용 여부를 확인한다.

**프로젝트와의 관계**: 프로젝트 지침(`project/`)이 이 팩보다 우선한다. 프로젝트는 이 팩의 패턴을 실제 클래스·본보기 파일로 구체화하고, 함정의 출처·재발 방지 테스트를 자기 `project/troubleshooting/` 에 번호로 연결한다.
