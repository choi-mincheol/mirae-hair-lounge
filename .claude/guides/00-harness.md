# 00. 하네스 지도 — AI 가 따르는 장치

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-02, T02-03 완료 시점)
> **언제 읽나**: **항상 (CLAUDE.md 가 자동으로 읽음)**
> **언제 고치나**: 하네스 장치(규칙·절차·지침·가드 테스트)가 바뀔 때 — 코드와 같은 커밋에서. 목차·전체 갱신 규칙: [README.md](README.md)

## 1. 구성

| 층 | 장치 | 역할 |
|---|---|---|
| 규칙 | `CLAUDE.md` | 절대 규칙(한글, 푸시 금지, 승인 항목, 비밀 값, 서버 직접 기동 금지 등), 기술 스택, 코딩 규칙 |
| 절차 | `.claude/skills/mirae-task/SKILL.md` | task 수행 순서: 계획·승인 → 브랜치 → 구현 → 테스트 → 빌드 → 기록 → 커밋 → 보고 |
| 지식 (현재) | **`.claude/guides/`** (이 폴더), `docs/02~09`, `docs/menus/`, `docs/tables/` | 지금 구조, 만드는 법, 설계 규칙 |
| 지식 (함정) | **`.claude/guides/troubleshooting/`** | 겪었던 실패의 증상 → 원인 → 해결 |
| 지식 (이력) | `docs/tasks/{TaskID}.md`, `docs/test-reports/*.html` | 결정 이유·대안, 실제 테스트 실행 증거 |
| 자동 가드 | 아래 테스트들 (빌드 실패로 강제) | 규칙을 사람 기억이 아닌 빌드가 지키게 함 |

## 2. 규칙을 강제하는 테스트 (깨지면 빌드 실패 — 끄거나 약화 금지)

| 테스트 | 막는 것 |
|---|---|
| `config/TemplateSecurityRulesTest` | 템플릿의 인라인 `<script>`·`<style>`·`style=`·`on*=`·`th:utext`·외부 스크립트, JS 의 `innerHTML`·`eval` 등 (CSP·XSS) |
| `config/TableDocsCoverageTest` | 마이그레이션에 있는 테이블의 `docs/tables/{테이블}.md` 누락·DDL 불일치 |
| `global/security/SecurityRulesIntegrationTest` | URL 권한(비로그인 401, 관리자 경로 403, 본인 정보 경로 허용) |
| `global/config/SecurityHeadersTest` | 화면·API 오류·정적 파일 응답의 보안 헤더(CSP 등) |
| `global/security/CsrfRealServerIntegrationTest` | **실제 서버**에서 CSRF 쿠키·토큰 흐름 (로그인, 로그인 후 화면 → 조회 → 변경 요청) |
| `global/error/*Test` | ProblemDetail 형식(`code`·`timestamp`·`errors` 최상위), 오류 코드의 제목·문구·`type` 규칙, `/error` 응답 |
| `config/EnvFileEncodingTest`, `ProdLoggingPropertiesTest`, `RedisPropertiesTest`, `DevLoginPropertiesTest` | 설정 키·인코딩·운영 로그·제거된 개발 계정이 되살아나지 않음 |
| `support/db/FlywayMigrationTest`, `user/mapper/UserSchemaTest` | 마이그레이션 적용, 제약·권한(로그 테이블 수정·삭제 불가 등) |

## 3. 빌드 전제
- 로컬 Redis 실행 중 (`brew services start redis`) — 꺼져 있으면 테스트가 **건너뛰지 않고 실패**한다
- PostgreSQL 설치 불필요 — 테스트·개발 실행 모두 embedded PostgreSQL 18 이 자동 기동
- 비밀 값: `~/.mirae/mirae.env` (권한 600) — `MIRAE_JWT_SECRET`, `MIRAE_REDIS_PASSWORD` 등. 저장소에 넣지 않는다
- 명령: `caffeinate -i ./gradlew clean build` (긴 빌드 중 맥 잠자기 방지) → `./gradlew testRecord ...` (`gradle/test-record.gradle`)

---
