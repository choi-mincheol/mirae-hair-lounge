# 스택 함정 — 트랜잭션 · 업무 로직

> 스택 공통 지식 (프로젝트 무관). 형식: [README.md](README.md)

### S-030 실패 횟수·실패 기록이 저장되지 않는다
- **원인**: `@Transactional` 은 RuntimeException 에 롤백 → "기록하고 예외를 던지는" 로직의 기록이 사라짐. **Mock 단위 테스트로는 절대 드러나지 않음**
- **해결**: `@Transactional(noRollbackFor = 업무예외.class)` 또는 기록을 `REQUIRES_NEW`(`TransactionTemplate`)로 분리. DB 통합 테스트로 확인
- **참고**: REQUIRES_NEW 로 분리한 기록의 저장 실패는 잡아서 로그로 (업무 트랜잭션 보호, 로그에는 예외 종류만 — 입력값 노출 방지)

### S-031 Mock 테스트에서 생성된 ID 가 null (NullPointerException)
- **원인**: Mock Mapper 는 MyBatis 처럼 `useGeneratedKeys` ID 를 채우지 않음
- **해결**: `willAnswer(inv -> { inv.<Param>getArgument(0).setId(9L); return 1; }).given(mapper).insert(any())`

### S-032 계정 존재 여부가 응답 시간으로 새어 나간다
- **해결**: 없는 아이디도 가짜 해시와 비교를 수행해 응답 시간을 맞춘다. 실패 문구도 구분하지 않는다
