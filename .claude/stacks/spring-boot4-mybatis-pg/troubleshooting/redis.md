# 스택 함정 — Redis (Spring Data Redis · Lettuce)

> 스택 공통 지식 (프로젝트 무관). 형식: [README.md](README.md)

### S-060 카운터에 TTL 이 안 붙어 영구히 남는다
- **원인**: `INCR` → `EXPIRE` 순서면 사이에 장애 시 TTL 누락
- **해결**: `SET key 0 NX EX ttl` 후 `INCR` (TTL 유지)

### S-061 Redis 값이 이상한 바이트로 저장된다
- **원인**: 기본 `RedisTemplate` 은 Java 직렬화 (역직렬화 취약점 여지)
- **해결**: 문자열 직렬화 `redisTemplate` 빈 정의 — 기본 빈은 `@ConditionalOnMissingBean(name = "redisTemplate")` 라 같은 이름이면 교체됨

### S-062 Redis 가 꺼져 있어도 앱이 뜨고 원인을 모른다
- **원인**: Lettuce 는 지연 연결 + 자동 재연결
- **해결**: 기동 시 명시적 PING 확인 로그. 인증·세션 경로는 Redis 장애 시 거부(fail-closed)

### S-063 여러 키를 한 번에 바꿔야 한다 (경쟁 상태)
- **해결**: Lua 스크립트로 원자 처리. 단일 Redis 전제에서 KEYS 에 선언하지 않은 키를 다루는 스크립트는 클러스터 전환 시 재설계 필요
