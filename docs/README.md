# 미래미용마트 ERP — 문서 목차

## 설계 문서
| # | 문서 | 내용 |
|---|---|---|
| 01 | [요구사항 정의서](01-requirements.md) | 목표, 사용자·권한, 기능 목록, **추천 기능**, 확인 필요 사항 |
| 02 | [아키텍처 설계](02-architecture.md) | 시스템 구성, 기술 버전, 인증(서버 세션 + PostgreSQL 세션 저장소 + 쿠키) 흐름, ProblemDetail |
| 03 | [DB 설계](03-database.md) | ERD, 테이블 규칙, 인덱스, 마이그레이션 계획 |
| 04 | [API 명세](04-api-spec.md) | REST 공통 규칙, 전체 API 목록 |
| 05 | [보안·ISMS 체크리스트](05-security-isms.md) | 통제 항목별 구현 방법·Task·상태 |
| 06 | [개인 PC 운영 가이드](06-local-pc-operation.md) | 설치, 비밀 값, 배포, 백업, 운영 보안 |
| 07 | [개발 로드맵](07-roadmap.md) | Phase/Task 목록, Git 전략, 진행 상태 |
| 08 | [DB 테이블 정의서](08-table-spec.md) | 테이블별 컬럼·타입·제약·인덱스, DB 계정 권한 (설계 기준) |
| - | [**생성된 테이블 명세서 · DDL**](tables/README.md) | 실제 생성된 테이블마다 명세 + DDL (`docs/tables/`) |
| 09 | ~~Redis 활용 가이드~~ | T11-02 에서 Redis 와 함께 삭제 (2026-12-16) — 이전 내용은 Git 이력 |
| 10 | [개발 환경 준비 · 두 PC 인수인계](10-dev-environment.md) | 맥북·윈도우 PC 개발 준비(Git·JDK 25·IntelliJ 만 — 공유 실행 구성), 두 PC 를 오가며 이어서 작업하는 절차, 윈도우 첫 점검, 개발 DB 초기화 |
| 11 | [공통 부품 정리 계획](11-common-parts-plan.md) | 화면·서버에 복사된 코드(쪽 넘기기·날짜·기간 검사 등)를 공통 부품으로 옮기는 계획 — T10-02~04 (모두 완료) |
| - | [**AI 개발 하네스 ① 범용** → `.claude/harness/`](../.claude/harness/README.md) | 원칙(자동 로드)·지침 유지보수 규칙·템플릿(CLAUDE.md·계획서·작업 기록·보고·보안 체크리스트) — **다른 프로젝트에 재사용** |
| - | [**② 스택 공통** → `.claude/stacks/spring-boot4-mybatis-pg/`](../.claude/stacks/spring-boot4-mybatis-pg/README.md) | Spring Boot 4·MyBatis·PostgreSQL·Security·Redis·Thymeleaf 공통 패턴과 함정(S-) — 같은 스택 프로젝트에 재사용 |
| - | [**③ 이 프로젝트** → `.claude/project/`](../.claude/project/README.md) | 하네스 구성·불변 규칙(자동 로드), 현재 구조, 공통 부품, 테스트 기준, 레시피, 고유 함정(P-) |

> `.claude` 는 숨김 폴더 — Finder 에서는 `Cmd+Shift+.`, IntelliJ·GitHub 에서는 그대로 보인다.

## 메뉴별 기능 설계서
| 메뉴 | 문서 | 기능 ID |
|---|---|---|
| M01 | [인증 / 계정](menus/M01-auth.md) | F-AUTH |
| M02 | [사용자 관리](menus/M02-user.md) | F-USER |
| M03 | [상품 관리](menus/M03-product.md) | F-PRD |
| M04 | [거래처(미용실) 관리](menus/M04-customer.md) | F-CUS |
| M05 | [판매 관리](menus/M05-sales.md) | F-SAL |
| M06 | [재고 관리](menus/M06-inventory.md) | F-INV |
| M07 | [대시보드](menus/M07-dashboard.md) | F-DSH |
| M08 | [(추천) 미수금 / 수금](menus/M08-receivable.md) | F-RCV |
| M09 | [시스템 관리](menus/M09-system.md) | F-SYS |
| M10 | [사용 설명서 (도움말)](menus/M10-help.md) | — |

## Task 작업 기록
- [작업 기록 템플릿](../.claude/harness/templates/task-record.md) (하네스 범용 템플릿)
- [T00-01 프로젝트 규칙·설계 문서](tasks/T00-01.md)
- [T00-02 Gradle / Spring Boot 프로젝트 생성](tasks/T00-02.md)
- [T00-03 공통 오류 처리 (ProblemDetail)](tasks/T00-03.md)
- [T00-04 PostgreSQL + Flyway + MyBatis 기반 (embedded 개발 DB)](tasks/T00-04.md)
- [T00-05 Redis 연결 설정 + 연결 테스트](tasks/T00-05.md)
- [T00-06 공통 레이아웃·CSS·api.js·보안 헤더](tasks/T00-06.md)
- [T00-07 AI 개발 하네스 문서 (개발 가이드·문제 해결 모음)](tasks/T00-07.md)
- [T00-08 하네스 3층 구조 — 범용·스택·프로젝트 (재사용용)](tasks/T00-08.md)
- [T00-09 하네스 문서 검사 테스트 (지침 ↔ 코드 일치, 재사용용)](tasks/T00-09.md)
- [T00-10 윈도우 개발 환경 지원 (맥북·윈도우 두 PC)](tasks/T00-10.md)
- [T01-01 사용자·접속기록 스키마, UserMapper, 비밀번호 정책, BCrypt](tasks/T01-01.md)
- [T01-02 JwtProvider (발급·검증, 시크릿 필수)](tasks/T01-02.md)
- [T01-03 로그인 API + 실패 잠금 + IP 요청 제한](tasks/T01-03.md)
- [T01-04 JWT 인증 필터 + SecurityConfig + 로그인 화면](tasks/T01-04.md)
- [T01-05 토큰 재발급·로그아웃·유휴 연장·동시 세션 제한](tasks/T01-05.md)
- [T01-06 비밀번호 변경 화면/API · 최초 로그인 변경 강제](tasks/T01-06.md)
- [T01-07 초기 관리자 계정 부트스트랩](tasks/T01-07.md)
- [T01-08 접속기록 저장](tasks/T01-08.md)
- [T02-01 사용자 목록·상세 API + 공통 페이징](tasks/T02-01.md)
- [T02-02 사용자 등록·수정·잠금 해제·비밀번호 초기화 API](tasks/T02-02.md)
- [T02-03 사용자 관리 화면](tasks/T02-03.md)
- [T03-01 상품 카테고리 API + 상품·옵션(SKU) 스키마](tasks/T03-01.md)
- [T03-02 상품 등록(옵션·자동 채번)·목록·상세 API](tasks/T03-02.md)
- [T03-03 상품 수정·판매중지·삭제 + 옵션 관리 API](tasks/T03-03.md)
- [T03-04 상품 관리 화면 + 카테고리 화면](tasks/T03-04.md)
- [T04-01 거래처 스키마 + 등록·목록·상세 API (연락처 마스킹)](tasks/T04-01.md)
- [T04-02 거래처 수정·상태 변경·삭제 API (비활성·삭제 ADMIN URL 규칙)](tasks/T04-02.md)
- [T04-03 거래처 관리 화면](tasks/T04-03.md)
- [T05-01 재고·재고이력 스키마 + 재고 현황 API](tasks/T05-01.md)
- [T05-02 입고·재고 조정 등록 API](tasks/T05-02.md)
- [T05-03 재고 이력 조회 API](tasks/T05-03.md)
- [T05-04 재고 화면 + 재고 금액](tasks/T05-04.md)
- [T06-01 판매 스키마 + 판매 등록(DRAFT) API](tasks/T06-01.md)
- [T06-02 판매 목록 / 상세 / 수정 / 삭제(DRAFT) API](tasks/T06-02.md)
- [T06-03 판매 확정(재고 차감) / 취소(재고 복원) API](tasks/T06-03.md)
- [T06-04 판매 화면 (목록·등록/수정·상세·확정·취소)](tasks/T06-04.md)
- [T06-05 거래명세서 인쇄](tasks/T06-05.md)
- [T07-01 대시보드 요약·매출 통계 API](tasks/T07-01.md)
- [T07-02 대시보드 화면](tasks/T07-02.md)
- [T08-01 감사 로그 (1부)](tasks/T08-01.md)
- [T08-02 감사 로그 조회 화면](tasks/T08-02.md)
- [T08-02b 접속기록 조회 화면](tasks/T08-02b.md)
- [T08-01b 감사 로그 적용 2부](tasks/T08-01b.md)
- [T09-01 외상(미수금)·수금 기록 — 스키마·API](tasks/T09-01.md)
- [T09-01b 미수금 현황·수금 내역 화면](tasks/T09-01b.md)
- [T09-07 판매 등록 화면 지난번 판매 단가 표시 (특별 단가 대체)](tasks/T09-07.md)
- [T09-03 재구매 주기 알림 — 이번 주 연락할 미용실](tasks/T09-03.md)
- [T09-04 CSV 다운로드 — 공통 부품 + 판매 목록](tasks/T09-04.md)
- [T09-04b CSV 다운로드 — 상품·거래처 목록](tasks/T09-04b.md)
- [T10-01 사용 설명서(도움말) 화면](tasks/T10-01.md)
- [T10-02 목록 화면 쪽 넘기기·조회·초기화 공통화](tasks/T10-02.md)
- [T10-03 날짜 도우미·기본 기간·일시 표시 공통화](tasks/T10-03.md)
- [T10-04 서버 조회 기간 검사·빈 글자 처리 공통화](tasks/T10-04.md)
- [T11-01 서버 세션 로그인 전환 (JWT 삭제, 세션은 PostgreSQL)](tasks/T11-01.md)
- [T11-02 Redis 완전 제거](tasks/T11-02.md)
- [T11-03 어느 PC 에서 받아도 바로 실행 (실행 구성 공유)](tasks/T11-03.md)

## 테스트 실행 기록 (HTML)
- [테스트 실행 기록 목록](test-reports/README.md) — task 별로 실제 실행한 테스트 결과를 브라우저로 확인

## 화면 메뉴 구조
```
미래미용마트 ERP
├─ 대시보드                (M07)
├─ 판매 관리               (M05)  판매 목록 / 판매 등록
├─ 재고 관리               (M06)  재고 현황 / 입출고 이력
├─ 상품 관리               (M03)  상품 / 카테고리
├─ 거래처 관리             (M04)
├─ (추천) 미수금 관리       (M08)
├─ 관리자 ─ 사용자 관리     (M02)   ※ ADMIN 전용
│         ├ 감사 로그       (M09)
│         └ 접속 기록       (M09)
├─ 내 정보 ─ 비밀번호 변경  (M01)
└─ 도움말 ─ 사용 설명서     (M10)  모든 화면에 "이 화면 사용법"
```
