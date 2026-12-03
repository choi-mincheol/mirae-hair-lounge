# AI 개발 하네스 (범용)

> AI 가 코드를 작성하고 사람이 검토하는 프로젝트를 위한 **작업 하네스**. 규칙·절차·지식·자동 검증으로 AI 가 같은 품질로 개발·유지보수하게 만든다.
> 이 폴더(`harness/`)와 절차 스킬(`skills/dev-task/`)은 **프로젝트·기술과 무관** — 다른 프로젝트에 그대로 복사해 쓴다.

## 1. 3층 구조

```
CLAUDE.md                      프로젝트 규칙·설정 (프로젝트마다 작성) — 아래 ★ 파일을 @ 로 자동 로드
.claude/
├─ harness/                    ① 범용 — 원칙★ · 유지보수 규칙 · 템플릿   ← 복사
├─ skills/dev-task/SKILL.md    절차 (범용) — 프로젝트 값은 CLAUDE.md "프로젝트 설정" 에서 읽음   ← 복사
├─ stacks/{스택}/              ② 스택 — 같은 기술 스택 공통 패턴·함정(S-)   ← 같은 스택이면 복사
└─ project/                    ③ 프로젝트 — 하네스 구성★·불변 규칙★·구조·부품·테스트·레시피·고유 함정(P-)   ← 프로젝트마다 작성
```
- **우선순위**: `CLAUDE.md` > `project/` > `stacks/` > `harness/`
- **자동 로드(★)**: `CLAUDE.md` 맨 위의 `@.claude/harness/principles.md`, `@.claude/project/00-harness.md`, `@.claude/project/01-invariants.md` — 매 대화 시작 시 함께 읽힌다
- **작업별 필수**: `CLAUDE.md` 의 "작업 유형별 필수 지침" 표 → 계획서의 "참고한 지침" 으로 검토자가 확인

| 파일 | 내용 |
|---|---|
| [principles.md](principles.md) ★ | 범용 원칙 11개 (승인, 작게, 비밀 값, Git, 테스트, 검증, 실패 기록, 보고, 지침 유지) |
| [maintenance.md](maintenance.md) | 3층 분류 규칙, 지침 갱신 트리거, 문제 해결 항목 형식, 하네스 개선 반영 |
| [templates/CLAUDE.md.template](templates/CLAUDE.md.template) | 새 프로젝트의 `CLAUDE.md` 틀 (프로젝트 설정·작업 유형별 필수 지침 포함) |
| [templates/project-guides.md](templates/project-guides.md) | `project/` 층 파일 구성과 각 파일의 틀 |
| [templates/plan.md](templates/plan.md) | 작업 계획서 (승인 요청) |
| [templates/task-record.md](templates/task-record.md) | 작업 기록 (유지보수 이력) |
| [templates/report.md](templates/report.md) | 완료 보고 |
| [templates/security-checklist.md](templates/security-checklist.md) | 보안 체크리스트 틀 (ISMS 관점 — 인증·웹·개인정보·로그·암호화·운영) |

## 2. 새 프로젝트에 도입하기

1. `.claude/harness/`, `.claude/skills/dev-task/` 를 복사한다
2. 같은 기술 스택이면 `.claude/stacks/{스택}/` 도 복사한다 (없으면 첫 함정을 겪을 때 새 스택 팩을 만든다)
3. `templates/CLAUDE.md.template` 로 프로젝트 루트 `CLAUDE.md` 를 쓴다 — 특히 **프로젝트 설정(하네스 매개변수)** 표와 **작업 유형별 필수 지침** 표
4. `templates/project-guides.md` 대로 `.claude/project/` 를 만든다. 처음에는 `00-harness.md`·`01-invariants.md` 만 채워도 된다 — 나머지는 첫 몇 개 task 를 하며 채운다
5. 제품 문서 위치(요구사항·설계·작업 기록·테스트 기록)를 정해 `CLAUDE.md` 문서 위치 표에 적는다
6. 첫 task 로 "규칙을 빌드로 강제하는 가드 테스트"(예: 금지 패턴 정적 검사, 문서-스키마 일치)를 하나 이상 만든다. 스택 팩에 **하네스 문서 검사 테스트** 원본(`tools/`)이 있으면 함께 도입한다 — 지침의 링크·경로·이름·함정 번호와 범용 층의 프로젝트 정보 누출을 빌드가 검사
7. 회사 저장소라면 AI 도구 설정을 저장소에 두는 것이 회사 정책에 맞는지 먼저 확인한다

## 3. 개선 반영 (역류)

- 프로젝트에서 범용 원칙·템플릿·스택 지식을 고쳤다면 하네스 원본에도 반영한다 (권장: 하네스를 별도 저장소로 두고 프로젝트에는 복사)
- 반영 전 확인: `harness/`·`stacks/` 에 프로젝트 이름·클래스명·경로·Task ID·개인 정보가 없는가 (`maintenance.md` 1장)

## 4. 변경 이력
| 버전 | 날짜 | 내용 |
|---|---|---|
| 1.0 | 2026-12-02 | 최초 — 3층 구조(범용·스택·프로젝트), 원칙 11개, 템플릿 6종, Spring Boot 4·MyBatis·PostgreSQL 스택 팩 |
| 1.1 | 2026-12-03 | 하네스 문서 검사 테스트 — 스택 팩 `tools/` 원본 + 프로젝트 설정 파일(`harness-check.properties`), 도입 단계 6 보강 |
