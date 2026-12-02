# 문제 해결 — Redis

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-060 카운터에 TTL 이 안 붙어 영구히 남는다
- **원인**: `INCR` → `EXPIRE` 순서면 사이에 장애 시 TTL 누락
- **해결**: `SET key 0 NX EX ttl` 후 `INCR` (TTL 유지)
- **출처**: T01-03

### TS-061 같은 Refresh Token 으로 두 요청이 모두 재발급에 성공
- **원인**: 비교 → 교체 사이 경쟁
- **해결**: Lua 스크립트로 원자 처리, 회전 직후 10초 유예 (`RedisSessionStore` ROTATE)
- **출처**: T01-05

### TS-062 Redis 값이 이상한 바이트로 저장된다
- **원인**: 기본 `RedisTemplate` 은 Java 직렬화
- **해결**: 문자열 직렬화 `redisTemplate` 빈 정의(같은 이름이면 기본 빈 교체) — `RedisConfig`
- **출처**: T00-05
