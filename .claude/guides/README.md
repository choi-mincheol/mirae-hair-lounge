# 개발 지침 (AI 개발·유지보수 하네스)

> 이 폴더는 **AI 가 이 저장소에서 개발할 때 반드시 따르는 지침**이다. 사람(검토자)도 여기서 구조와 규칙을 파악한다.
> 프로젝트 전체 규칙은 루트 [`CLAUDE.md`](../../CLAUDE.md), 작업 절차는 [`skills/mirae-task/SKILL.md`](../skills/mirae-task/SKILL.md).

## 읽히는 방식
| 구분 | 파일 | 어떻게 읽히나 |
|---|---|---|
| ★ 항상 | [00-harness.md](00-harness.md), [01-invariants.md](01-invariants.md) | `CLAUDE.md` 의 `@` 가져오기로 **매 대화 자동 로드** — 건너뛸 수 없음 |
| 작업별 필수 | 아래 표 | `CLAUDE.md` 8장 "작업 유형별 필수 지침" 표에 따라 작업 전에 읽고, **계획서에 "참고한 지침"으로 적는다** (검토자가 확인) |
| 실패 시 | [troubleshooting/](troubleshooting/README.md) | 예상과 다른 실패 → 먼저 검색, 새 함정은 추가 |

## 파일 목록
| 파일 | 내용 |
|---|---|
| [00-harness.md](00-harness.md) ★ | 하네스 구성, 규칙을 강제하는 가드 테스트, 빌드 전제 |
| [01-invariants.md](01-invariants.md) ★ | 불변 규칙 — 바꾸면 보안·운영 사고 (바꾸려면 승인) |
| [02-structure.md](02-structure.md) | 현재 코드 구조 (파일 단위), 구현된 테이블 |
| [03-common-parts.md](03-common-parts.md) | 공통 부품 사용법 — 오류 응답, 목록·정렬, 로그인 사용자·시간·권한, 세션, MyBatis, 화면·JS·CSS |
| [04-testing.md](04-testing.md) | 테스트 종류별 작성 기준, 본보기, 주의점 |
| [recipes/new-menu.md](recipes/new-menu.md) | 메뉴 하나(CRUD) 추가 순서 + 본보기 파일 + **완료 체크리스트** |
| [recipes/new-table.md](recipes/new-table.md) | 테이블 추가·변경 (승인 필요) |
| [recipes/config-deps.md](recipes/config-deps.md) | 설정값 추가, 새 의존성 (승인 필요) |
| [troubleshooting/](troubleshooting/README.md) | 문제 해결 모음 — 분야별 8개 파일, `TS-0XX` 번호 |

## 지침 갱신 규칙 (하네스 유지보수)
> 지침이 코드와 어긋나면 AI 가 없는 파일·낡은 패턴을 따라가게 된다. **코드를 바꾼 커밋에서 지침도 함께 고친다.**

| 상황 | 고칠 파일 |
|---|---|
| 하네스 장치(규칙·절차·가드 테스트)가 바뀌었다 | `00-harness.md` |
| 깨면 안 되는 규칙이 생겼다 / 승인을 받아 바꿨다 | `01-invariants.md` |
| 새 패키지·주요 파일이 생겼다 | `02-structure.md` |
| 새 공통 부품·패턴을 만들었다 (예: 파일 업로드, 엑셀 다운로드) | `03-common-parts.md` (사용법 + 본보기 경로) |
| 테스트 방식·본보기가 바뀌었다 | `04-testing.md` |
| 레시피 순서·본보기가 바뀌었다, 새 유형의 반복 작업이 생겼다 | `recipes/` (새 레시피 파일 추가 가능 — 이 표와 `CLAUDE.md` 8장 표에도 등록) |
| 예상 못 한 실패를 겪고 원인을 확인했다 (제품 결함·테스트 함정·환경 모두) | `troubleshooting/{분야}.md` + `troubleshooting/README.md` 목록 |
| 지침 내용이 코드와 다르다는 걸 발견했다 | 즉시 고치고 작업 기록에 "지침 정정" 으로 남긴다 |
