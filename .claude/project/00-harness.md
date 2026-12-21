# 00. 하네스 지도 — AI 가 따르는 장치

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-17, T10-04 완료 시점)
> **언제 읽나**: **항상 (CLAUDE.md 가 자동으로 읽음)**
> **언제 고치나**: 하네스 장치(규칙·절차·지침·가드 테스트)가 바뀔 때 — 코드와 같은 커밋에서. 목차: [README.md](README.md) · 갱신 규칙: [../harness/maintenance.md](../harness/maintenance.md)

## 1. 구성 (3층 하네스)

| 층 | 위치 | 역할 |
|---|---|---|
| 규칙 (프로젝트) | `CLAUDE.md` | 사용자 지시·절대 규칙, 기술 스택·버전·승인 이력, **프로젝트 설정(하네스 매개변수)**, 작업 유형별 필수 지침 |
| ① 범용 | `.claude/harness/` | 프로젝트·기술과 무관한 원칙(★ 자동 로드)·지침 유지보수 규칙·템플릿 |
| 절차 (범용) | `.claude/skills/dev-task/SKILL.md` | task 수행 순서: 계획·승인 → 브랜치 → 구현 → 테스트 → 빌드 → 기록 → 스테이징 → 보고 → (사용자 확인 후) 커밋 (프로젝트 값은 CLAUDE.md 에서) |
| ② 스택 | `.claude/stacks/spring-boot4-mybatis-pg/` | 같은 스택 공통 패턴·함정(`S-0XX`) |
| ③ 프로젝트 | `.claude/project/` (이 폴더) | 이 프로젝트의 구조·공통 부품·불변 규칙·레시피·고유 함정(`P-0XX`) |
| 제품 문서 | `docs/` | 요구사항·설계·API·DB·보안 체크리스트·운영·로드맵·메뉴 설계, 작업 기록·테스트 기록 (이력) |
| 자동 가드 | 아래 테스트들 (빌드 실패로 강제) | 규칙을 사람 기억이 아닌 빌드가 지키게 함 |

## 2. 규칙을 강제하는 테스트 (깨지면 빌드 실패 — 끄거나 약화 금지)

| 테스트 | 막는 것 |
|---|---|
| `config/TemplateSecurityRulesTest` | 템플릿의 인라인 `<script>`·`<style>`·`style=`·`on*=`·`th:utext`·외부 스크립트, JS 의 `innerHTML`·`eval` 등 (CSP·XSS) |
| `config/TableDocsCoverageTest` | 마이그레이션에 있는 테이블의 `docs/tables/{테이블}.md` 누락·DDL 불일치 |
| `global/security/SecurityRulesIntegrationTest` | URL 권한(비로그인 401, 관리자 경로 403, 본인 정보 경로 허용, 상품 메뉴 변경 요청 ADMIN — 컨트롤러가 없어도 403, 거래처 비활성·삭제 ADMIN, 감사 로그·접속기록 API ADMIN — 입력이 틀려도 403, 수금 삭제 ADMIN) |
| `global/config/SecurityHeadersTest` | 화면·API 오류·정적 파일 응답의 보안 헤더(CSP 등) |
| `global/security/CsrfRealServerIntegrationTest` | **실제 서버**에서 CSRF 쿠키·토큰 흐름 (로그인, 로그인 후 화면 → 조회 → 변경 요청) |
| `domain/auth/SessionLifecycleIntegrationTest`, `LoginFlowIntegrationTest` | 로그인 세션 규칙 (세션 고정 방지·로그아웃 즉시 무효·동시 2개·유휴 30분·절대 12시간·위조 쿠키, 쿠키 속성·세션 속성에 비밀번호 없음 — T11-01. 로그인 전 세션 없음은 `CsrfRealServerIntegrationTest`) |
| `global/error/*Test` | ProblemDetail 형식(`code`·`timestamp`·`errors` 최상위), 오류 코드의 제목·문구·`type` 규칙, `/error` 응답 |
| `config/EnvFileEncodingTest`, `ProdLoggingPropertiesTest`, `DevLoginPropertiesTest` | 설정 키·인코딩·운영 로그·제거된 개발 계정이 되살아나지 않음 |
| `config/RunConfigurationTest` | IntelliJ 공유 실행 구성(`.run/MiraeApplication.run.xml`)의 실행 클래스·모듈 이름, 환경변수·비밀 값·prod 프로파일 없음 (T11-03) |
| `config/SessionStackGuardTest` | **걷어낸 JWT·Redis 가 되살아나지 않음** — Spring Session JDBC 의존성·`initialize-schema: never`, Redis·JWT 의존성·설정 키·비밀 값 참조·import 없음, 세션 쿠키 yml 설정 없음(S-045), `mirae.env` 는 선택 (T11-02) |
| `support/db/FlywayMigrationTest`, `user/mapper/UserSchemaTest`, `product/mapper/ProductSchemaTest`, `customer/mapper/CustomerSchemaTest`, `inventory/mapper/InventorySchemaTest`, `sales/mapper/SalesSchemaTest`, `global/audit/AuditSchemaTest`, `receivable/mapper/ReceiptSchemaTest` | 마이그레이션 적용, 제약·권한(공급가액+세액=합계·확정/취소 일시, 로그 테이블·재고 원장·감사 로그 수정·삭제 불가, 감사 로그 행위·대상 enum ↔ CHECK, 수금 금액 > 0·방법 enum ↔ CHECK, 재고 음수 불가, 기존 옵션 재고 행 채움, 옵션명 중복·코드 재사용 금지, 번호 숫자만·사업자번호 부분 유일 등) |
| `config/ToolbarMarkupTest` | 목록 화면 검색 줄: 체크박스는 `toolbar-check`(같은 줄), 카드(요약·반복 실패 목록 등)는 검색 줄 아래 (화면마다 검색 줄 자리 같게) |
| `config/ListPageGuardTest` | **목록 화면 공통 부품** (T10-02): 화면 템플릿에 쪽 넘기기 버튼·안내 id 직접 작성 금지(공통 조각 `fragments/list :: pagination` 만), 조각을 쓰는 화면은 스크립트가 `listPage.attach` 로 연결·표가 `page-info` 를 가리킴, 화면 JS 에 `renderPagination` 사본·버튼 직접 연결 금지, `scripts` 조각이 `list-page.js` 를 실음 |
| `config/DateHelperGuardTest` | **날짜 도우미** (T10-03): 화면 JS 에 `toDateValue`·`today`·`formatDateTime`·`formatDate` 사본·`padStart` 날짜 조립 금지, `ui.js` 가 날짜 함수 6개를 `window.ui` 로 내보냄 |
| `config/ServerCommonPartsGuardTest` | **서버 공통 부품** (T10-04): 조회 기간 오류 문구는 `global/common/SearchPeriod` 에만(서비스에 기간 검사 사본 금지), `blankToNull` 정의·`isBlank() ? null` 은 `global/util/Texts` 에만 |
| `config/HelpCoverageTest` | **사용 설명서 누락**: 좌측 메뉴 키·화면의 `sidebar('키')`(설명서 자신 `help` 포함)마다 `templates/help/index.html` 의 절·목차, 모든 절에 찾기용 핵심어(`data-keywords`), 설명서 그림은 흐름도 SVG 만·파일 존재·쓰이지 않는 SVG, 관리자 절은 관리자 블록 안 (T10-01) |
| `config/HarnessDocsTest` | **하네스 문서 ↔ 코드 불일치**: 깨진 링크·`@` 자동 로드 경로, 지침의 파일·클래스·메서드 이름, 함정 번호(`S-`/`P-`), 범용·스택 층의 프로젝트 정보, 자동 로드 파일 길이(60줄), 스택 팩 원본과 동기화. 프로젝트 값은 `.claude/project/harness-check.properties` (외부 라이브러리 클래스는 `refs.external` 에) |

## 3. 빌드 전제
- 개발 PC 2대 (맥북·윈도우) — OS 별 명령은 `CLAUDE.md` 11장, 윈도우 준비·인수인계는 `docs/10-dev-environment.md`
- 외부 서버 없음 — Redis 불필요 (T11-02 에서 삭제), 로그인 세션은 PostgreSQL
- PostgreSQL 설치 불필요 — 테스트·개발 실행 모두 embedded PostgreSQL 18 이 자동 기동
- 비밀 값: 개발에 **필수 값 없음**. 개인 설정(최초 관리자 등)은 저장소 밖 `~/.mirae/mirae.env`(선택, macOS 권한 600) — 저장소에 넣지 않는다
- 명령: macOS `caffeinate -i ./gradlew clean build` (잠자기 방지) / Windows(Git Bash) `./gradlew clean build` → `./gradlew testRecord ...` (`gradle/test-record.gradle`)

---
