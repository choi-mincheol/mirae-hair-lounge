# 문제 해결 — 테스트 작성

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-032 테스트를 정말 돌렸는지 / 테스트가 정말 검증하는지 모르겠다
- **해결**: 핵심 규칙을 일부러 고장 내 실패를 확인하고 원복. `testRecord` HTML 로 실제 실행 결과를 남김
- **주의**: `testRecord` 직전 실행은 **전체 `clean build`** 여야 한다 (부분 실행 결과를 기록했다가 정정한 적 있음)
- **출처**: T00-04, T01-04

### TS-033 Mapper·통합 테스트가 다른 테스트의 데이터 때문에 결과가 달라진다
- **원인**: embedded PostgreSQL 은 테스트 클래스 간 **공유**. `@SpringBootTest` 통합 테스트는 데이터를 커밋한다 (앱 계정은 로그 테이블을 지울 수도 없음)
- **해결**: 고유 접두어(UUID 일부) 아이디로 만들고 그 접두어로만 조회. "전체 건수"·"마지막 관리자" 처럼 전역 상태에 의존하는 규칙은 단위 테스트로 검증
- **출처**: T02-01, T02-02

### TS-034 등록 일시 정렬 테스트가 우연히 통과/실패
- **원인**: 한 트랜잭션 안의 PostgreSQL `now()` 는 같은 값
- **해결**: 테스트에서 `created_at` 을 직접 지정 (`UPDATE … SET created_at = ?`)
- **출처**: T02-01

### TS-035 테스트 후 Redis 15번 DB 에 키가 남는다
- **원인**: 로그인·로그아웃이 만드는 부수 키(`auth:user-sessions:{id}`, `auth:blacklist:{jti}`, `auth:login-rate:{ip}`)를 정리 목록에 넣지 않음, 고정 사용자 ID 사용
- **해결**: 로그인 성공 시 세션 키 자동 등록, 로그아웃 테스트는 블랙리스트 키 등록, 사용자 ID 는 고유하게. 빌드 후 `redis-cli -n 15 --scan` 으로 0개 확인. 남았으면 **키 이름을 지정해** 삭제 (`FLUSHDB` 금지)
- **출처**: T01-05, T01-06, T01-08

### TS-036 로그인 통합 테스트가 갑자기 401 (요청 한도)
- **원인**: IP 당 분당 20회 제한 + 1초 지연
- **해결**: `mirae.auth.rate-limit-delay=0s`, 요청마다 다른 `remoteAddr` (`r.setRemoteAddr("xx-" + UUID)`)
- **출처**: T01-03

### TS-037 "만료된 토큰" 상황을 15분 기다리지 않고 재현
- **해결**: 같은 `JwtProperties` + 과거 고정 `Clock` 으로 `new JwtProvider(...)` 를 만들어 발급
- **출처**: T01-05

### TS-038 테스트 실행이 수십 분 걸린다
- **원인**: 빌드 중 맥이 잠듦 (`pmset -g log` 로 확인)
- **해결**: `caffeinate -i ./gradlew clean build`
- **출처**: T01-04

### TS-039 Redis 가 꺼져 있을 때 health 테스트가 "expected 200 but was 503" 으로만 실패
- **해결**: 같은 빌드의 `RedisIntegrationTest` 실패 메시지(해결 방법 안내)를 본다 → `brew services start redis`
- **출처**: T00-05

### TS-040 테스트 단언이 너무 넓어 엉뚱한 필드에 걸림
- **예**: "응답에 password 필드 없음" 검사가 `mustChangePassword` 에 걸림
- **해결**: 검사 의도에 맞게 좁힌다 (`hash` 포함 필드 없음). 실패 시 먼저 "제품 결함 vs 테스트 오류" 구분
- **출처**: T02-01, T00-06(화면 본문 문구 오탐)

### TS-041 렌더링 HTML 비교 테스트가 속성 순서 때문에 실패
- **원인**: Thymeleaf 출력의 속성 순서가 템플릿 작성 순서와 다를 수 있음
- **해결**: 전방탐색 정규식으로 순서 무관하게 — `<a(?=[^>]*is-active)(?=[^>]*aria-current="page")[^>]*href="/admin/users"`
- **출처**: T02-03
