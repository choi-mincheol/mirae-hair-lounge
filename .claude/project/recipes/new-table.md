# 레시피 — 테이블 추가·변경 (승인 필요)

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-03, T05-01 완료 시점)
> **언제 읽나**: 테이블·컬럼·인덱스·제약을 추가하거나 바꿀 때
> **언제 고치나**: 마이그레이션 규칙·테이블 문서 양식이 바뀔 때 — 코드와 같은 커밋에서. 목차: [../README.md](../README.md) · 갱신 규칙: [../../harness/maintenance.md](../../harness/maintenance.md)

1. `V{다음번호}__{설명}.sql` — 식별자 `IDENTITY`, 일시 `TIMESTAMPTZ`, 코드값 `VARCHAR + CHECK`(Java enum 이름과 같게), 금액 `NUMERIC(12,0)`
2. 앱 계정 권한은 V1 의 `ALTER DEFAULT PRIVILEGES` 로 자동. 로그 테이블·원장(고치지 않는 이력, 예: `inventory_transaction`)은 `REVOKE UPDATE, DELETE … FROM ${appUser}` + 권한 테스트(42501)
   - 기존 행마다 부속 행이 필요하면(예: 옵션마다 재고 행) 같은 마이그레이션에서 `INSERT … SELECT` 로 채우고, 임시 스키마 테스트로 확인 (`../04-testing.md` 스키마 줄)
3. `docs/tables/{테이블}.md` (개요 → 컬럼 → 제약 → 인덱스 → 권한 → DDL → 변경 이력) — DDL 은 마이그레이션과 **글자까지 같게** (`TableDocsCoverageTest`)
4. enum ↔ CHECK 제약 일치 테스트 (본보기: `LoginHistoryMapperTest.allEnumValuesAcceptedByDb`)
