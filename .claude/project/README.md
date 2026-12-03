# 프로젝트 지침 — 미래미용마트 ERP (하네스 ③ 프로젝트 층)

> 이 프로젝트에만 해당하는 지침. 범용 원칙은 [`../harness/`](../harness/README.md), 기술 스택 공통 지식은 [`../stacks/spring-boot4-mybatis-pg/`](../stacks/spring-boot4-mybatis-pg/README.md).
> **우선순위**: `CLAUDE.md`(사용자 지시) > `project/` > `stacks/` > `harness/` — 충돌하면 위가 이긴다.

## 읽히는 방식
| 구분 | 파일 | 어떻게 읽히나 |
|---|---|---|
| ★ 항상 | [00-harness.md](00-harness.md), [01-invariants.md](01-invariants.md) | `CLAUDE.md` 의 `@` 가져오기로 매 대화 자동 로드 |
| 작업별 필수 | 아래 파일들 | `CLAUDE.md` "작업 유형별 필수 지침" 표대로 읽고 계획서 "참고한 지침" 에 적는다 |
| 실패 시 | [troubleshooting/](troubleshooting/README.md) + 스택 팩 troubleshooting | 먼저 검색, 새 함정은 분류해서 추가 |

## 파일 목록
| 파일 | 내용 |
|---|---|
| [00-harness.md](00-harness.md) ★ | 이 프로젝트의 하네스 구성, 규칙을 강제하는 가드 테스트, 빌드 전제 |
| [01-invariants.md](01-invariants.md) ★ | 불변 규칙 — 바꾸면 보안·운영 사고 (바꾸려면 승인) |
| [02-structure.md](02-structure.md) | 현재 코드 구조 (파일 단위), 구현된 테이블 |
| [03-common-parts.md](03-common-parts.md) | 공통 부품 사용법 + 본보기 경로 (스택 패턴의 이 프로젝트 구현) |
| [04-testing.md](04-testing.md) | 테스트 종류별 작성 기준·본보기 |
| [recipes/new-menu.md](recipes/new-menu.md) | 메뉴(CRUD) 추가 순서 + 본보기 + 완료 체크리스트 |
| [recipes/new-table.md](recipes/new-table.md) | 테이블 추가·변경 (승인 필요) |
| [recipes/config-deps.md](recipes/config-deps.md) | 설정값·의존성 (의존성은 승인 필요) |
| [troubleshooting/](troubleshooting/README.md) | 이 프로젝트 고유 함정 `P-0XX` + 스택 항목 `S-0XX` 의 출처·재발 방지 연결 |

## 갱신 규칙
지침 갱신 규칙(어떤 변경이면 어느 파일을 고치나, 스택/프로젝트 분류)은 [`../harness/maintenance.md`](../harness/maintenance.md). 코드를 바꾼 커밋에서 지침도 함께 고친다.
