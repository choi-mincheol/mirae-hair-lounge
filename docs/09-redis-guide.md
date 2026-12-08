# 09. Redis 활용 가이드 (입문자용)

> - Redis 를 처음 접하는 사람을 위해 **무엇이고, 왜 쓰고, 이 프로젝트의 어느 기능에서 어떻게 쓰는지** 정리한 문서이다.
> - 설계 원본은 `02-architecture.md` 4장(인증·세션 설계)이고, 이 문서는 그 내용을 풀어서 설명한다. 둘이 다르면 **02 문서가 기준**이며, 설계를 바꿀 때는 두 문서를 함께 고친다.
> - 관련 Task: T00-05(연결 설정), T01-03(로그인 요청 제한), T01-05(세션·재발급·로그아웃), T01-06(비밀번호 변경 후 세션 종료), T08-03(운영 보안 설정)
> - 작성: 2026-12-01 (아래 코드는 **설계 예시**이며, 실제 코드는 각 Task 에서 승인 후 작성한다)

---

## 1. Redis 가 뭔가요?

**메모리에 데이터를 두는 아주 빠른 "키-값 저장소"** 입니다. 거대한 `Map<String, 값>` 이 별도 프로그램(서버)으로 떠 있다고 생각하면 됩니다.

| 비교 | PostgreSQL (우리 DB) | Redis |
|---|---|---|
| 저장 위치 | 디스크 | 메모리 (필요하면 디스크에 스냅샷) |
| 데이터 모양 | 테이블·행·열, SQL | 키 → 값 (문자열, 해시, 집합 등) |
| 강점 | 정확성·관계·트랜잭션·영구 보관 | 속도, **자동 만료(TTL)** |
| 이 프로젝트에서 | 상품·거래처·판매·재고 등 **모든 업무 데이터** | 로그인 세션 같은 **잠깐 쓰고 버리는 데이터만** |

### 꼭 알아야 할 개념 3가지

**① 키(Key)** — 데이터 이름. 관례상 `:` 로 구분합니다. 예) `auth:session:7f3a...`

**② TTL(Time To Live, 만료 시간)** — 키에 "30분 뒤 자동 삭제" 를 걸 수 있습니다. **이 프로젝트가 Redis 를 쓰는 가장 큰 이유**입니다. DB 였다면 만료된 행을 지우는 배치 작업을 따로 만들어야 하지만, Redis 는 알아서 지웁니다.

**③ 자료형** — 이 프로젝트는 3가지만 씁니다.

| 자료형 | 쉽게 말하면 | Java 로 치면 | 우리 용도 |
|---|---|---|---|
| String | 값 하나 | `String` | 블랙리스트 표시, 요청 횟수 카운터 |
| Hash | 필드 여러 개 묶음 | `Map<String, String>` | 로그인 세션 1건의 정보 |
| Sorted Set | 점수로 정렬된 집합 | `TreeMap<점수, 값>` 비슷 | 사용자별 세션 목록(생성 시각 순) |

### 직접 만져보기 (터미널)
```bash
# 비밀번호는 ~/.mirae/mirae.env 에 있음. --askpass 로 입력하면 명령 기록에 남지 않는다.
redis-cli --askpass

127.0.0.1:6379> SET hello world EX 10     # hello=world 저장, 10초 뒤 자동 삭제
127.0.0.1:6379> GET hello                 # → "world"
127.0.0.1:6379> TTL hello                 # → 남은 초 (예: 7)
127.0.0.1:6379> GET hello                 # 10초 후 → (nil)  자동으로 사라짐
127.0.0.1:6379> KEYS auth:*               # (개발 PC 에서만) 우리 앱이 만든 키 확인
```
> ⚠️ `KEYS *` 는 키가 많으면 Redis 를 멈추게 할 수 있어 **운영에서는 쓰지 않는다**. 개발 PC 확인용으로만 사용한다.

---

## 2. 왜 Redis 를 쓰나요? (JWT 만으로는 부족한 이유)

이 프로젝트는 로그인 후 **JWT(Access Token)** 를 쿠키로 줍니다. JWT 는 서버가 서명한 "출입증" 이라, 서버는 DB 를 보지 않고도 서명만 확인하면 됩니다. 빠르지만 **약점**이 있습니다.

| JWT 만 쓸 때의 문제 | 결과 | Redis 로 해결 |
|---|---|---|
| 한 번 발급하면 만료(15분) 전까지 **취소할 방법이 없다** | 로그아웃해도 훔친 토큰은 15분간 유효 | 로그아웃한 토큰 ID 를 **블랙리스트**에 등록 |
| "30분간 아무것도 안 하면 로그아웃" 을 할 수 없다 | ISMS 세션 타임아웃(A-8) 미충족 | 세션에 **30분 TTL**, 요청마다 연장 |
| 관리자가 특정 사용자를 **강제 로그아웃** 시킬 수 없다 | 퇴사자·계정 탈취 대응 불가 | 세션 키 삭제 = 즉시 로그아웃 |
| 같은 계정으로 몇 대에서 로그인했는지 모른다 | 동시 접속 제한 불가 | 사용자별 세션 목록(Sorted Set) |
| 로그인 무차별 대입 공격 횟수를 셀 곳이 없다 | ISMS W-11 미충족 | IP별 **1분짜리 카운터** |

> **한 줄 요약**: JWT 는 "빠른 출입증", Redis 는 "출입증을 언제든 회수할 수 있는 출입 명부" 이다.

### 왜 이걸 PostgreSQL 에 안 두나요?
- 모든 요청마다 세션을 확인하므로 **아주 자주 읽고 쓴다** → 메모리 저장소가 적합
- 만료 처리를 **TTL 로 자동화** → 정리 배치 불필요
- 업무 데이터와 분리 → 세션 데이터가 날아가도 **업무 데이터에는 영향 없음** (다시 로그인하면 끝)

---

## 3. 이 프로젝트의 Redis 키 전체 목록

| 키 | 자료형 | 값 | TTL | 쓰는 기능 | Task |
|---|---|---|---|---|---|
| `auth:session:{sid}` | Hash | userId, refreshTokenHash, 이전 refreshTokenHash, 최초 로그인 시각, IP, User-Agent | **30분** (요청마다 다시 30분으로 연장) | 로그인 세션, 유휴 타임아웃, 토큰 재발급 | T01-03, T01-05 |
| `auth:user-sessions:{userId}` | Sorted Set | 멤버=sid, 점수=생성 시각 | 12시간 | 동시 세션 2개 제한, 비밀번호 변경 시 전체 종료 | T01-05, T01-06 |
| `auth:blacklist:{jti}` | String | `1` | Access Token 의 **남은 유효시간** | 로그아웃한 토큰 즉시 무효화 | T01-05 |
| `auth:login-rate:{ip}` | String (숫자) | 1분간 로그인 요청 횟수 | 1분 | 무차별 대입 방어 (IP당 분당 20회) | T01-03 |

- `sid` = 세션 ID (로그인할 때마다 새로 만드는 난수), `jti` = JWT 하나하나의 고유 ID
- `auth:login-rate:{ip}` 는 T01-03 에서 `02-architecture.md` 4.3 키 표에 추가했다.
- 구현 현황: `auth:session:{sid}` 생성·`auth:login-rate:{ip}` — T01-03 ✅ / 존재 확인 — T01-04 ✅ / 조회·연장·회전·삭제·`auth:user-sessions`(동시 2개)·`auth:blacklist` — T01-05 ✅ (Lua 원자 처리)
- 모든 키에 **반드시 TTL 을 건다.** (TTL 없는 키가 쌓이면 메모리가 계속 늘어남)

### 저장하지 않는 것 (보안 원칙)
- **Refresh Token 원문은 저장하지 않는다.** SHA-256 해시만 저장 → Redis 내용이 유출돼도 토큰으로 쓸 수 없음
- 비밀번호, 개인정보(연락처 등)는 Redis 에 넣지 않는다.
- IP·User-Agent 는 "어디서 로그인했나" 확인용으로만 세션에 둔다. (접속기록은 DB `login_history` 에 별도 저장 — ISMS 1년 보관)

---

## 4. 기능별 동작 상세

### 4.1 로그인 — F-AUTH-01 (T01-03)
```
사용자가 아이디/비밀번호 입력 → POST /api/v1/auth/sessions
 1) [Redis] auth:login-rate:{ip} 없으면 0 + TTL 60초로 만들고(SET NX EX), 1 증가(INCR) — TTL 이 빠지는 일이 없게 (T01-03 구현)
            → 20 초과면 비밀번호 검사도 하지 않고 401 + 지연 응답
 2) [DB]    사용자 조회, 잠금 여부, BCrypt 비밀번호 비교
            → 실패면 실패 횟수 +1 (5회 → 30분 잠금)  ※ 잠금은 DB 에 저장 (Redis 아님)
 3) 성공하면 sid(세션 ID) 생성, Refresh Token(난수) 생성
 4) [Redis] auth:session:{sid} 에 { userId, RT 해시, 로그인 시각, IP, UA } 저장, TTL 30분
 5) [Redis] auth:user-sessions:{userId} 에 sid 추가
            → 이미 2개면 가장 오래된 세션 삭제 (동시 세션 2개 제한, 요구사항 Q6: PC + 노트북)
 6) Access Token(JWT, 15분, 안에 sid·jti 포함) + Refresh Token 을 HttpOnly 쿠키로 응답
```
> 💡 **로그인 실패 잠금은 DB, 요청 횟수 제한은 Redis** 인 이유: 계정 잠금은 서버를 재시작해도 유지돼야 하고 관리자가 화면에서 풀어야 하므로 DB. IP 요청 횟수는 1분만 의미가 있어 TTL 이 딱 맞는 Redis.

### 4.2 매 요청마다 — 인증 필터 (T01-04, T01-05)
화면을 열거나 API 를 호출할 때마다 `JwtAuthenticationFilter` 가 실행됩니다.
```
 1) 쿠키에서 Access Token 꺼내 서명·만료 확인 (Redis 안 씀, 순수 계산)
 2) [Redis] auth:blacklist:{jti} 있나?            → 있으면 401 (로그아웃된 토큰)
 3) [Redis] auth:session:{sid} 있나?              → 없으면 401 (30분 무활동, 강제 로그아웃 등)
 4) 최초 로그인 시각 + 12시간 지났나?              → 지났으면 세션 삭제 후 401 (절대 시간 제한)
 5) [Redis] auth:session:{sid} TTL 을 다시 30분으로 연장 (EXPIRE)  ← "슬라이딩" 유휴 타임아웃
 6) 통과 → 컨트롤러 실행
```
- 이 과정 덕분에 **30분 동안 아무 요청이 없으면 세션 키가 자동으로 사라져** 다음 요청에서 로그아웃됩니다. (ISMS A-8)
- 요청 1번에 Redis 2~3회 조회지만, 같은 PC 안의 메모리 조회라 **1ms 미만**입니다.

### 4.3 토큰 재발급 (회전) — F-AUTH-03 (T01-05)
Access Token 은 15분이면 만료되므로, 만료되면 Refresh Token 으로 새로 받습니다.
```
 1) Access Token 만료 + Refresh Token 쿠키 있음
 2) [Redis] auth:session:{sid} 에서 저장된 RT 해시와 비교
 3) 일치 → 새 RT 생성, 세션의 RT 해시를 새 것으로 교체 (이전 해시는 "이전 RT 해시" 칸에 보관)
          새 Access Token + 새 RT 쿠키 발급 → 사용자는 아무것도 모르고 계속 사용
 4) "이전 RT 해시" 와 일치 = 이미 한 번 쓰고 버린 RT 가 다시 들어옴
          → 누군가 토큰을 훔쳐 쓴 것으로 간주 (재사용 탐지)
          → [Redis] 그 사용자의 모든 세션 삭제, DB 접속기록에 TOKEN_REUSE 기록
```
> 💡 **회전(rotation)** 을 하는 이유: RT 를 한 번 쓰면 버리기 때문에, 훔친 RT 와 진짜 사용자의 RT 중 하나는 반드시 "이미 버린 RT" 가 됩니다. 둘 중 누가 먼저 쓰든 두 번째 사용 시점에 탈취가 드러납니다.

**T01-05 에서 확정한 설계**
- 비교와 교체를 **Redis Lua 스크립트로 한 번에** 실행합니다 (`RedisSessionStore` 의 ROTATE 스크립트). 두 요청이 동시에 같은 RT 로 재발급해도 하나만 회전에 성공합니다.
- 회전 직후 **10초 유예**: 직전 RT 가 10초 안에 오면(여러 탭) Access Token 만 새로 주고, 그 뒤에 오면 재사용(탈취)으로 봅니다.
- Refresh Token 형식은 `{세션ID}.{난수}` — 세션을 찾을 수 있게 앞에 세션 ID 를 붙였습니다.
- 세션 Hash 필드: `userId`, `role`, `name`(DB 없이 재발급), `rtHash`, `prevRtHash`, `rotatedAt`, `loginAt`, `ip`, `ua`

### 4.4 로그아웃 — F-AUTH-04 (T01-05)
```
DELETE /api/v1/auth/sessions/current
 1) [Redis] auth:session:{sid} 삭제                       → Refresh Token 즉시 무효
 2) [Redis] auth:user-sessions:{userId} 에서 sid 제거
 3) [Redis] auth:blacklist:{jti} = 1, TTL = 토큰 남은 시간 → Access Token 도 즉시 무효
 4) 쿠키 삭제, 204 응답
```
- 블랙리스트 TTL 을 **토큰 남은 시간**으로 거는 이유: 토큰이 어차피 만료되면 블랙리스트에 있을 필요가 없으므로, 그 시점에 Redis 가 자동으로 지웁니다. 블랙리스트가 끝없이 쌓이지 않습니다.
- 사실 3)번이 없어도 2단계(4.2의 3번)에서 세션이 없어 막히지만, **두 겹으로 막는 방어**입니다.

### 4.5 비밀번호 변경 → 다른 기기 로그아웃 — F-AUTH-05 (T01-06)
```
 1) [DB]    비밀번호 변경
 2) [Redis] auth:user-sessions:{userId} 의 sid 목록 조회
 3) [Redis] 지금 쓰는 sid 를 뺀 나머지 세션 모두 삭제
```
- "비밀번호가 유출된 것 같아 바꿨다" 는 상황에서 **다른 곳에 로그인된 공격자를 즉시 쫓아내기** 위함입니다.
- 관리자 강제 로그아웃·계정 잠금(T02-02)도 같은 방식(해당 사용자 세션 전체 삭제)으로 처리합니다.

### 4.6 Redis 가 꺼져 있으면?
| 상황 | 동작 | 이유 |
|---|---|---|
| Redis 접속 불가 | 로그인·인증이 필요한 모든 요청 **실패(503 또는 401)** | 세션 확인을 건너뛰고 통과시키면 로그아웃된 토큰도 통과됨 → **안전한 쪽으로 실패(fail-closed)** |
| Redis 재시작 | 디스크 스냅샷이 있으면 세션 유지, 없으면 **모두 다시 로그인** | 업무 데이터는 DB 에 있으므로 손실 없음 |

- 운영 PC 에서는 로그인 시 자동 실행되게 하고(macOS `brew services`, Windows 는 Memurai 서비스 또는 WSL2 systemd), T08-03 운영 가이드에 점검 방법을 적는다.

---

## 5. 코드 구조 (어디에 무엇을 만드나)

### 5.1 의존성 (T00-05 추가 완료, 2026-12-01 승인)
```groovy
// Spring Data Redis: 내부적으로 Lettuce 라는 Redis 접속 라이브러리를 사용 (Lettuce 7.5.2, Boot 관리 버전)
implementation 'org.springframework.boot:spring-boot-starter-data-redis'
// 테스트: @DataRedisTest (Redis 관련 빈만 띄우는 가벼운 테스트)
testImplementation 'org.springframework.boot:spring-boot-starter-data-redis-test'
```

### 5.2 설정 (`application-*.yml`, T00-05 구현)
```yaml
# application.yml (공통)
spring:
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      database: 0            # 앱은 0번 DB (자동 테스트는 15번)
      connect-timeout: 2s    # 접속·응답이 2초 안에 없으면 실패 → 요청이 끝없이 대기하지 않게
      timeout: 2s
      client-name: mirae-erp

# application-local.yml (개발) — 비밀번호 파일을 앱이 직접 읽는다 → IntelliJ 설정 불필요
spring:
  config:
    import: optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]   # 인코딩 지정 필수 (없으면 한글 값이 깨짐)
  data:
    redis:
      password: ${MIRAE_REDIS_PASSWORD}   # 기본값 없음 — 값이 없으면 기동 실패

# application-prod.yml (운영) — 실행 스크립트가 mirae.env 를 환경변수로 넣어 준다 (T08-03)
spring:
  data:
    redis:
      password: ${MIRAE_REDIS_PASSWORD}
```
- `mirae.env` 는 `키=값` 형식이라 `[.properties]` 힌트를 붙이면 Spring 이 properties 파일처럼 읽는다. 같은 이름의 OS 환경변수가 있으면 환경변수가 우선한다.
- 주의: properties 형식이라 값에 역슬래시(`\`)가 있으면 이스케이프로 해석된다 → 비밀번호는 `openssl rand -hex 32` 처럼 영숫자로 만든다.

### 5.3 패키지 배치
```
global/config/RedisConfig.java              ← (T00-05 ✅) 기본 redisTemplate 을 문자열 직렬화로 교체 (Java 직렬화 차단)
global/config/RedisConnectionChecker.java   ← (T00-05 ✅) 기동 직후 PING → 성공/실패(해결 방법 안내) 로그, 기동은 막지 않음
domain/auth/service/SessionStore.java       ← (T01-05) "세션 저장소" 인터페이스 — 서비스는 이것만 안다
domain/auth/service/RedisSessionStore.java  ← (T01-05) Redis 구현체 — 키 이름·TTL 은 여기에만 존재
domain/auth/service/LoginRateLimiter.java   ← (T01-03) IP별 로그인 요청 횟수 제한
global/security/JwtAuthenticationFilter.java ← (T01-04) 매 요청 블랙리스트·세션 확인
```
- **Redis 를 직접 다루는 코드는 위 구현체 몇 곳에만** 둡니다. 서비스·컨트롤러는 `SessionStore` 인터페이스만 쓰므로, 테스트할 때는 Mock 으로 바꿔 끼우고, 나중에 저장소를 바꿔도 서비스 코드는 그대로입니다.
- 값은 JSON 직렬화 대신 **문자열(StringRedisTemplate)** 로 저장합니다. `redis-cli` 로 봤을 때 사람이 바로 읽을 수 있고, Java 객체 직렬화의 보안 취약점(역직렬화 공격)을 피할 수 있습니다.
- Spring Boot 가 기본으로 만드는 `redisTemplate` 은 Java 직렬화를 쓰므로, `RedisConfig` 가 같은 이름의 **문자열 전용 템플릿으로 교체**해 두었습니다. 실수로 `redisTemplate` 을 주입받아도 안전하지만, 코드는 `StringRedisTemplate` 으로 작성합니다.
- 연결은 **처음 사용할 때** 맺어집니다(지연 연결). 그래서 Redis 가 꺼져 있어도 앱은 뜨며, 대신 기동 직후 `RedisConnectionChecker` 가 경고 로그로 알려 줍니다. `/actuator/health` 는 Redis 가 꺼지면 `DOWN`(503) 이 됩니다.

### 5.4 코드 예시 (설계 예시 — 실제 구현은 T01-05)
```java
/**
 * Redis 기반 로그인 세션 저장소.
 * - 키 이름과 TTL 정책은 이 클래스에만 둔다. (02-architecture.md 4.3)
 */
@Component
public class RedisSessionStore implements SessionStore {

    private static final Duration IDLE_TIMEOUT = Duration.ofMinutes(30);   // 유휴 타임아웃 (ISMS A-8)

    private final StringRedisTemplate redis;

    public RedisSessionStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 로그인 성공 시 세션을 만든다. 30분 TTL 을 걸어 무활동 시 자동 삭제되게 한다. */
    @Override
    public void create(String sid, long userId, String refreshTokenHash, String ip, String userAgent) {
        String key = "auth:session:" + sid;
        redis.opsForHash().putAll(key, Map.of(
                "userId", String.valueOf(userId),
                "rtHash", refreshTokenHash,          // 원문이 아닌 SHA-256 해시만 저장
                "loginAt", Instant.now().toString(),  // 절대 12시간 제한 계산용
                "ip", ip,
                "ua", userAgent));
        redis.expire(key, IDLE_TIMEOUT);
    }

    /** 요청이 들어올 때마다 호출: 세션이 살아 있으면 TTL 을 다시 30분으로 늘린다. */
    @Override
    public boolean touch(String sid) {
        // expire 는 키가 있으면 true, 이미 만료되어 없으면 false 를 돌려준다.
        return Boolean.TRUE.equals(redis.expire("auth:session:" + sid, IDLE_TIMEOUT));
    }

    /** 로그아웃: 세션 삭제 + Access Token 을 남은 시간만큼 블랙리스트에 등록. */
    @Override
    public void logout(String sid, String jti, Duration tokenRemaining) {
        redis.delete("auth:session:" + sid);
        redis.opsForValue().set("auth:blacklist:" + jti, "1", tokenRemaining);
    }
}
```

---

## 6. 테스트 방법

| 대상 | 방식 | 이유 |
|---|---|---|
| 서비스 (로그인, 로그아웃 등) | `SessionStore` 를 **Mockito Mock** 으로 대체 | Redis 없이 업무 규칙만 빠르게 검증 (`02-architecture.md` 7장: test 프로파일 = Redis Mock) |
| `RedisSessionStore` 자체 (키·TTL 이 정확한지) | **설치된 로컬 Redis 의 15번 DB** 로 통합 테스트 (`@DataRedisTest(properties = "spring.data.redis.database=15")`, 예시: `global/config/RedisIntegrationTest`) — 2026-12-01 승인 | 실제 Redis 동작(TTL 만료, Lua 원자 처리)은 Mock 으로 검증 불가. 새 의존성 없이 운영과 같은 Redis 8 사용 |
| 수동 확인 | 서버 기동 후 로그인 → `redis-cli` 로 `auth:session:*` 키·`TTL` 확인 | 육안 확인용 |

**로컬 Redis 통합 테스트 규칙**
- ⚠️ **빌드(`./gradlew build`) 할 때 Redis 가 실행 중이어야 한다.** 꺼져 있으면 테스트가 건너뛰지 않고 Redis 실행 안내(macOS `brew services start redis` / Windows `docs/10-dev-environment.md`)와 함께 **실패**한다. (앱 전체를 띄우는 테스트도 health 가 503 이 되어 실패)
- 테스트는 **15번 DB** 만 쓴다 → 앱(0번)의 개발 세션을 건드리지 않는다.
- 키에는 실행마다 다른 접두사(`test:{task}:{UUID}:`)를 붙이고, 테스트가 끝나면 **만든 키만** 지운다. `FLUSHDB`·`FLUSHALL` 은 쓰지 않는다.

---

## 7. 개발 PC / 운영 PC 설정 현황

> 개발 PC 는 맥북·윈도우 2대다 (T00-10). 아래 표는 맥북 기준. **윈도우 개발 PC** 의 Redis 는 방식 미정(WSL2 추천 / Memurai) — 처음 윈도우에서 개발할 때 정하고 [10-dev-environment.md](10-dev-environment.md) 2.3·5장에 기록한다. 접속 범위(127.0.0.1)·`requirepass` 원칙은 같다.

| 항목 | 개발 PC — 맥북 (2026-12-01 설치) | 운영 PC (T08-03) |
|---|---|---|
| 버전 | Redis 8.12.0 (Homebrew) | 8.x |
| 실행 | `brew services start redis` (로그인 시 자동 실행) | 동일 |
| 접속 범위 | `bind 127.0.0.1 ::1` (이 PC 안에서만) | 동일 (ISMS O-1) |
| 비밀번호 | `requirepass` 설정 — 값은 `~/.mirae/mirae.env` 의 `MIRAE_REDIS_PASSWORD` (권한 600) | 동일 |
| 설정 파일 | `/opt/homebrew/etc/redis.conf` (권한 600, 원본 백업 `redis.conf.bak`) | 동일 |
| 위험 명령 차단 | 미적용 (개발 편의) | `FLUSHALL`, `CONFIG` 등 비활성 (ISMS O-2) |
| 앱 접속 설정 | ✅ T00-05 — 앱이 `~/.mirae/mirae.env` 를 직접 읽음 (IntelliJ 설정 불필요), 0번 DB | 실행 스크립트가 환경변수로 주입 |

### 자주 쓰는 명령 (맥북 — 윈도우 WSL2 는 `brew services` 대신 `sudo systemctl status|restart redis-server`, Memurai 는 `memurai-cli`)
```bash
brew services list                 # redis 가 started 인지 확인
brew services restart redis        # 재시작 (설정 변경 후)
redis-cli ping                     # → NOAUTH 가 나오면 "비밀번호 보호 중" 으로 정상
redis-cli --askpass ping           # 비밀번호 입력 → PONG 이면 정상
redis-cli --askpass CLIENT LIST    # 접속 중인 프로그램 목록 — 앱이 떠 있으면 name=mirae-erp 가 보인다
```

---

## 8. 자주 묻는 질문

**Q. Redis 데이터가 다 날아가면 큰일 나나요?**
A. 아니요. Redis 에는 로그인 세션만 있으므로 **모든 사용자가 다시 로그인**하면 끝입니다. 상품·판매·재고 같은 업무 데이터는 전부 PostgreSQL 에 있습니다.

**Q. 백업해야 하나요?**
A. 필요 없습니다. 백업 대상은 PostgreSQL 뿐입니다. (`06-local-pc-operation.md` 백업 절차)

**Q. 유료인가요?**
A. 직접 설치하는 Redis Open Source 는 무료입니다. 수정 없이 내 PC 에서 백엔드로 쓰는 경우 라이선스(AGPLv3 등) 상 의무도 없습니다. 유료는 Redis Cloud / Enterprise 뿐입니다.

**Q. 1인 회사 PC 1대인데 Redis 까지 필요한가요?**
A. 사용자가 적어도 **"로그아웃 즉시 무효화", "30분 무활동 자동 로그아웃"** 은 ISMS 통제 항목이라 필요합니다. 이를 DB 테이블로 구현할 수도 있지만, Redis 의 TTL 을 쓰면 만료 정리 코드를 따로 만들 필요가 없어 더 단순합니다. (요구 스택으로 확정된 사항)
