# 레시피 — 메뉴 하나(CRUD) 추가하기

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-16, T10-02 완료 시점)
> **언제 읽나**: 새 메뉴·화면·API 를 만들 때 (계획 단계에서 변경 대상 파일을 이 표로 잡는다)
> **언제 고치나**: 레시피 순서·본보기가 바뀔 때 — 코드와 같은 커밋에서. 목차: [../README.md](../README.md) · 갱신 규칙: [../../harness/maintenance.md](../../harness/maintenance.md)

> 본보기: **사용자 관리**(T02-01~03). 상품·거래처·판매 등 대부분 이 순서를 따른다. 단계마다 해당 본보기 파일을 열어 구조를 맞춘다.
> 한 task = 한 기능. 보통 ① 스키마+조회 API ② 변경 API ③ 화면 으로 나눈다.

| # | 할 일 | 만들/고칠 파일 | 본보기 |
|---|---|---|---|
| 0 | 설계 확인: 메뉴 문서의 기능 ID·규칙·API·권한·시나리오, 테이블 정의서 | `docs/menus/Mxx`, `docs/08-table-spec.md` | — |
| 1 | (스키마 필요 시 · **승인 필요**) 마이그레이션 + 테이블 문서 | `db/migration/V{n}__*.sql`, `docs/tables/{테이블}.md`, `docs/tables/README.md` | `V2__…sql`, `docs/tables/app_user.md` |
| 2 | 도메인 모델·enum | `domain/{d}/domain/` | `AppUser`, `UserStatus`, `UserSortColumn` |
| 3 | Mapper 인터페이스 + XML | `domain/{d}/mapper/`, `resources/mapper/{d}/` | `UserMapper` + `UserMapper.xml` |
| 4 | 요청·응답 DTO (record, 검증 어노테이션, 민감값 `toString` 마스킹) | `domain/{d}/dto/` | `UserCreateRequest`, `UserSummaryResponse`, `UserCreateResponse` |
| 5 | 서비스 — 조회(`@Transactional(readOnly = true)`)·변경 분리, 규칙은 서비스에 | `domain/{d}/service/` | `UserQueryService`, `UserCommandService` |
| 6 | 오류 코드 | `global/error/ErrorCode` | `USER_NOT_FOUND`, `LOGIN_ID_DUPLICATED` |
| 7 | REST 컨트롤러 — 201+Location / 200 / 204, `@Valid`, `@PreAuthorize` | `domain/{d}/api/` | `UserAdminApiController` |
| 8 | (권한 규칙이 새로 필요하면 · **승인 필요**) URL 규칙 — 조회는 모두·변경만 ADMIN 이면 HttpMethod 별 규칙 필수 (S-042) | `global/config/SecurityConfig` | `PRODUCT_MENU_APIS`(변경 전부 ADMIN), `CUSTOMER_MENU_APIS`(PATCH·DELETE 만 ADMIN), `SYSTEM_MENU_APIS`(관리자 전용 조회 — 입력값 있는 GET 도 403 이 먼저) |
| 9 | 화면 컨트롤러 + 템플릿 + JS + 메뉴 링크 + CSS | `domain/{d}/web/`, `templates/{d}/`, `static/js/{d}/`, `layout.html`, `app.css` | `ProductPageController`, `products.html`, `products.js` (공통 도우미 `ui.js`, 역할별 노출) · 목록 화면의 쪽 넘기기·[조회]·[초기화] 는 공통 부품 연결만 (`fragments/list :: pagination` + `window.listPage.attach` — `../03-common-parts.md` 6절, T10-02) · 관리자 전용 화면은 `UserAdminPageController`, `admin-users.html` · 등록·수정은 모두·일부만 관리자 + 개인정보 원문은 `CustomerPageController`, `customers.html`, `customers.js` |
| 9b | **사용 설명서 절** (T10-01 — 2026-12-11 사용자 지시 "신규 기능이 개발되면 메뉴얼에도 설명·사용법을 같이") — 새 메뉴 키면 같은 id 의 절 + 목차 링크 + 찾기용 핵심어(`data-keywords`) + 목록 화면이면 검색 줄은 화면 조각 불러오기(`th:fragment="search"` → `th:replace`, 손으로 그리지 않음), 기존 화면이 바뀌면 그 절의 화면 모형(.mock)·번호 표·자주 묻는 질문·권한 표 | `templates/help/index.html`, (흐름도가 필요하면) `static/images/help/*.svg`, `docs/menus/M10-help.md` | `templates/help/index.html` 의 `sales` 절 · 규칙 `docs/menus/M10-help.md` 3장 |
| 10 | 테스트 (`../04-testing.md` 표대로) | `src/test/...` | 같은 이름의 `*Test` |
| 11 | 문서: 메뉴 문서(구현 규칙), `04-api-spec`, `05`(해당 ISMS 항목), 로드맵, 작업 기록, 테스트 기록 | `docs/...` | `docs/tasks/T02-02.md` |

**완료 체크리스트** (보고 전에 스스로 확인)
- [ ] 응답에 해시·비밀 값 없음 (테스트로 `doesNotExist` 확인 — 역할별로 null 이 되어 빠지는 칸은 본문 문자열로, S-044), 개인정보는 목록 마스킹·원문 조회 기록·`toString` 마스킹 (`../03-common-parts.md` 3절 Masking)
- [ ] 정렬·검색에 `${}` 없음, LIKE 이스케이프
- [ ] 변경 API: 비로그인 401, 권한 없음 403, CSRF 없음 403 테스트
- [ ] 화면: `CsrfRealServerIntegrationTest` 에 "화면 → JS 조회 → 변경 요청" 흐름 추가
- [ ] 토큰에 담긴 값을 바꾸는 기능이면 세션 종료/새 토큰 처리 (`03-common-parts.md` 4절)
- [ ] 중요 변경(등록·수정·삭제·상태 변경·권한)·개인정보 원문 조회는 감사 로그 기록 + 테스트 (`03-common-parts.md` 4.1절, 기록 규칙 `docs/menus/M09-system.md` 1.1)
- [ ] 사용 설명서(`templates/help/index.html`)에 새 메뉴 절·목차·핵심어 / 바뀐 버튼·규칙 반영 (`HelpCoverageTest` 는 절이 있는지만 본다 — 내용이 맞는지는 스스로 확인)
- [ ] 화면 JS·배치를 바꿨으면 테스트가 그린 실제 HTML 로 헤드리스 크롬에서 동작·위치 확인 (가짜 DOM·임시 문구만으로 끝내지 않기 — P-010)
- [ ] 일부러 고장 내기로 핵심 테스트가 실패하는지 확인 → 원복 → **전체 clean build** → `testRecord`
- [ ] 지침 갱신 필요 여부 확인 (`.claude/harness/maintenance.md` 의 갱신 규칙)

---
