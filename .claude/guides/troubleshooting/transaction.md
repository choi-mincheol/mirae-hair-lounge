# 문제 해결 — 트랜잭션 · 업무 로직

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-030 실패 횟수·실패 기록이 저장되지 않는다
- **원인**: `@Transactional` 은 RuntimeException 에 롤백 → "기록하고 예외를 던지는" 로직의 기록이 사라짐. **Mock 단위 테스트로는 절대 드러나지 않음**
- **해결**: `@Transactional(noRollbackFor = BusinessException.class)` 또는 기록을 `REQUIRES_NEW` 로 분리 (`LoginHistoryRecorder`). DB 통합 테스트로 확인
- **출처**: T01-03, T01-08

### TS-031 Mock 테스트에서 생성된 ID 가 null (NullPointerException)
- **원인**: Mock Mapper 는 MyBatis 처럼 `useGeneratedKeys` ID 를 채우지 않음
- **해결**: `willAnswer(inv -> { inv.<XxxParam>getArgument(0).setXxxId(9L); return 1; }).given(mapper).insert(any())`
- **출처**: T02-02
