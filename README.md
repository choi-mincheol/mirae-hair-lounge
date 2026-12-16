# 미래미용마트 ERP (mirae-hair-lounge)

미용실에 미용기구(파마기기, 파마약, 리무버, 가위 등)를 공급하는 **1인 도매업체를 위한 경량 ERP**입니다.
상품·거래처·판매·재고를 한 곳에서 관리하고, 개인 PC 한 대에서 설치·운영할 수 있도록 설계했습니다.

## 주요 기능
- 로그인 / 권한 관리 (관리자·일반) — 서버 세션(HttpOnly 쿠키, 세션은 PostgreSQL), ISMS 기본 통제
- 상품 등록·관리 (카테고리, 판매가, 안전재고)
- 거래처(미용실) 등록·관리 (개인정보 마스킹)
- 판매 등록 → 확정(재고 자동 차감) → 거래명세서 인쇄
- 재고 현황 / 입고 / 조정 / 입출고 이력
- 대시보드 (매출 요약, 재고 부족, 상위 상품·거래처)
- (추천) 미수금·수금 기록, 거래처별 특별 단가, 재구매 주기 알림

## 기술 스택
| 구분 | 기술 |
|---|---|
| Backend | Java 25, Spring Boot, Spring Security(서버 세션), MyBatis, Gradle |
| Frontend | Thymeleaf, Vanilla JavaScript (외부 CDN 미사용) |
| Database | PostgreSQL |
| Session | PostgreSQL (Spring Session JDBC) |
| Test | JUnit 5, Mockito, Spring Security Test |

## 문서
- [설계 문서 목차](docs/README.md)
- [개발 로드맵](docs/07-roadmap.md)
- [개인 PC 운영 가이드](docs/06-local-pc-operation.md)
- [개발 환경 준비 · 맥북/윈도우 두 PC 에서 이어서 작업하기](docs/10-dev-environment.md)

## 개발 방식
이 프로젝트의 코드는 AI(Claude Code)가 작성하고 사람이 검토합니다.
작업 규칙은 [CLAUDE.md](CLAUDE.md), 기능 개발 절차는 [SKILL.md](.claude/skills/dev-task/SKILL.md) 에 정의되어 있으며,
모든 작업은 Task 단위로 계획 승인 → 구현 → 테스트 → 작업 기록(`docs/tasks/`) → 커밋 순서로 진행됩니다.

AI 개발 하네스는 3층으로 구성됩니다 — [범용](.claude/harness/README.md)(다른 프로젝트에 재사용) · [스택 공통](.claude/stacks/spring-boot4-mybatis-pg/README.md)(Spring Boot 4·MyBatis·PostgreSQL) · [이 프로젝트](.claude/project/README.md).
