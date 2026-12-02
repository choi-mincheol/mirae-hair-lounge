# 02. 아키텍처 설계

## 1. 시스템 구성

```mermaid
flowchart LR
    subgraph PC["운영 PC (개인 PC 1대)"]
        B["브라우저<br/>(Thymeleaf 화면 + JS)"]
        subgraph APP["Spring Boot 앱 (127.0.0.1:8080)"]
            V["화면 컨트롤러<br/>/products, /sales-orders ..."]
            A["REST API<br/>/api/v1/**"]
            S["Service<br/>(트랜잭션/업무규칙)"]
            M["MyBatis Mapper"]
            SEC["Spring Security<br/>JWT 인증 필터"]
        end
        PG[("PostgreSQL<br/>127.0.0.1:5432")]
        RD[("Redis<br/>127.0.0.1:6379")]
        BK["백업 스크립트<br/>(일 1회 pg_dump)"]
    end
    B -- "HTML 요청 / fetch(JSON)" --> SEC
    SEC --> V & A
    A --> S --> M --> PG
    SEC -- "세션/블랙리스트 조회" --> RD
    BK --> PG
```

- **단일 애플리케이션**: 화면(Thymeleaf)과 API를 하나의 Spring Boot 앱이 제공한다. (프론트 서버 없음)
- 화면은 **서버에서 골격을 렌더링**하고, 목록 조회·저장은 **JS가 REST API를 호출**한다.
  → 같은 API를 나중에 모바일/다른 화면에서도 재사용 가능
- 모든 구성요소는 기본적으로 **127.0.0.1 에만 바인딩**하여 외부 노출을 차단한다.

---

## 2. 기술 스택과 버전 (2026-11-27 승인: Spring Boot 4.1.3, Flyway, embedded-postgres)

> Spring Boot는 공식적인 OSS "LTS" 제도가 없고, **마이너 버전별 약 13개월 OSS 지원**을 제공합니다.
> 2026-11-27 기준 GA 버전은 4.0.10 / 4.1.3 / 4.2.0 입니다.

| 구분 | 권장 버전 | 선정 이유 |
|---|---|---|
| Java | **25** (Corretto 25.0.5, LTS) | 요구사항, PC에 설치 확인됨 |
| Spring Boot | **4.1.3** (✅ 승인) | 패치가 3회 누적된 안정 버전 + **MyBatis Starter 4.1.0과 공식 짝**이 맞음, Java 25 지원 |
| (대안) | 4.2.0 | 최신 GA로 지원 기간이 가장 길지만 출시 직후이고 MyBatis Starter 호환 미검증 |
| MyBatis Starter | 4.1.0 | Boot 4.1 대응 |
| JWT | **Spring Security JOSE** (`spring-security-oauth2-jose`, Nimbus JOSE 10.9.1 — Boot 관리) | 요구사항(JWT). T01-02 에서 jjwt 대신 선택(2026-12-01 승인): jjwt JSON 모듈은 Jackson 2 전용(앱은 Jackson 3)·버전 직접 관리 필요 |
| Gradle | Wrapper 9.x (설치 불필요) | PC에 Gradle 미설치 → Wrapper로 고정 |
| PostgreSQL | 18 | 운영 PC에 Homebrew 설치 예정 |
| Redis | 8.x | 운영 PC에 Homebrew 설치 예정 |

### 의존성 계획

| 의존성 | 구분 | 승인 |
|---|---|---|
| spring-boot-starter-web(mvc), thymeleaf, security, validation, data-redis, actuator(health만) | 요구 스택 | 요구사항 범위 (data-redis + data-redis-test ✅ 승인 2026-12-01, T00-05) |
| mybatis-spring-boot-starter 4.1.0, postgresql(JDBC 드라이버) | 요구 스택 | ✅ 승인 (2026-12-01, T00-04) |
| spring-security-oauth2-jose (JWT 발급·검증) | 요구 스택(JWT) | ✅ 승인 (2026-12-01, T01-02) — 최초 계획의 jjwt 대체 |
| thymeleaf-extras-springsecurity6 (Boot 4 대응판) | 화면 권한 표시 | 요구사항 범위 |
| spring-boot-starter-test, spring-security-test, mybatis-spring-boot-starter-test | 테스트 | 요구사항 범위(jUnit) |
| **Flyway** (flyway-core, flyway-database-postgresql) | 스키마 버전 관리 | ✅ 승인 (2026-11-27). Boot 4 는 자동 설정이 별도 모듈이라 `spring-boot-starter-flyway`(flyway-core 포함)로 추가 (2026-12-01 승인) |
| **zonky embedded-postgres** 2.2.2 (`testAndDevelopmentOnly`, 운영 jar 제외) | Docker·설치 없이 실제 PostgreSQL 18 로 테스트 + **로컬 개발 실행** | ✅ 승인 (2026-11-27), 로컬 실행 확대·바이너리 BOM 18.7.0 (2026-12-01) |

> **Flyway를 쓰는 이유**: 개인 PC 운영 시 앱만 새 버전으로 교체하면 DB 스키마가 자동으로 맞춰져, 1인 운영자가 SQL을 손으로 돌리다 실수할 위험을 없앤다.
> **embedded-postgres를 쓰는 이유**: 운영 PC에 Docker가 없어 Testcontainers를 쓸 수 없다. H2는 PostgreSQL 문법(`FOR UPDATE`, `jsonb`, `ON CONFLICT`)을 완전히 흉내내지 못해 테스트 신뢰도가 떨어진다.

---

## 3. 패키지 구조

`CLAUDE.md` 4장 참조. 도메인별 수직 분할(`domain/{도메인}/api|web|service|mapper|domain|dto`) + 공통(`global/`).

### 화면 / API 경로 규칙
| 구분 | 경로 | 컨트롤러 | 응답 |
|---|---|---|---|
| 화면 | `/login`, `/dashboard`, `/products`, `/customers`, `/sales-orders`, `/inventories`, `/receivables`, `/admin/users`, `/admin/audit-logs` | `domain/*/web` | Thymeleaf HTML |
| API | `/api/v1/**` | `domain/*/api` | JSON / ProblemDetail |
| 정적 | `/css/**`, `/js/**`, `/images/**` | - | 정적 파일 |

---

## 4. 인증 · 세션 설계 (JWT + Redis + 쿠키)

### 4.1 설계 원칙
- Thymeleaf 화면 이동(일반 GET 요청)에도 인증이 실려야 하므로, 토큰은 `Authorization` 헤더가 아닌 **HttpOnly 쿠키**로 전달한다.
  → JS에서 토큰을 읽을 수 없어 **XSS로 토큰 탈취 불가**, localStorage 미사용
- 쿠키 인증은 CSRF에 노출되므로 **Spring Security CSRF 보호를 켜고**, 쿠키는 `SameSite=Strict`.
  - 토큰 저장 (T01-04): 서버 세션 없이(STATELESS) `XSRF-TOKEN` 쿠키(HttpOnly·SameSite=Strict)에 저장 → 헤더 이름 `X-XSRF-TOKEN`
  - 토큰 전달 (T00-06 구현): 화면 레이아웃의 `<meta name="_csrf">`·`<meta name="_csrf_header">` → `api.js` 가 변경 요청 헤더에 첨부. 토큰 저장소(세션/쿠키)를 바꿔도 화면·JS 는 그대로 동작한다. (최초 설계의 `XSRF-TOKEN` 쿠키 방식은 Spring Security 6+ 의 토큰 마스킹(BREACH 대응)과 맞추기 번거로워 메타 태그 방식 채택 — 저장소 선택은 T01-04)
- JWT 자체는 짧게(15분), **Redis 세션으로 유휴 타임아웃(30분)과 강제 로그아웃**을 통제한다.

### 4.2 토큰 정책
| 항목 | Access Token | Refresh Token |
|---|---|---|
| 형식 | JWT (HS256, 시크릿은 환경변수 `MIRAE_JWT_SECRET`, 256bit 이상 — 없거나 약하면 기동 실패, `iss=mirae-erp`. 구현: `global/security/jwt/JwtProvider`, T01-02) | 불투명 난수(256bit), Redis에는 **SHA-256 해시만 저장** |
| 만료 | 15분 | 유휴 30분(사용 시 연장) / 절대 12시간 |
| 쿠키 | `MIRAE_AT` HttpOnly, SameSite=Strict, Path=/, **세션 쿠키**(Max-Age 없음 — 브라우저 종료 시 삭제), Secure 는 `mirae.auth.cookie-secure`(HTTPS 도입 시 true) | `MIRAE_RT` 동일 (T01-03 구현, 사용자 승인 2026-12-01) |
| 클레임 | `sub`=userId, `role`, `sid`=세션ID, `name`=사용자 이름(T01-04 추가 — 상단 바 표시, 매 요청 DB 조회 회피), `jti`, `iat`, `exp`, `iss` | - |

### 4.3 Redis 키 설계
| 키 | 값 | TTL | 용도 |
|---|---|---|---|
| `auth:session:{sid}` | userId, refreshTokenHash, 발급시각, IP, UA | 30분(슬라이딩), 절대 12h는 값으로 검사 | 로그인 세션 / 유휴 타임아웃 |
| `auth:user-sessions:{userId}` | sid 집합(Sorted Set, 생성시각) | 12h | 동시 세션 수 제한 |
| `auth:blacklist:{jti}` | 1 | Access Token 잔여 만료시간 | 로그아웃된 AT 즉시 무효화 |
| `auth:login-rate:{ip}` | 1분간 로그인 요청 수 | 1분 (`SET NX EX` 후 `INCR` — TTL 누락 방지) | IP당 분당 20회 초과 거부 (T01-03, ISMS W-11) |

### 4.4 인증 흐름

```mermaid
sequenceDiagram
    autonumber
    participant B as 브라우저
    participant F as JWT 인증 필터
    participant API as AuthApi/Service
    participant R as Redis
    participant DB as PostgreSQL

    B->>API: POST /api/v1/auth/sessions {loginId, password}
    API->>DB: 사용자 조회, 잠금 여부 확인, BCrypt 비교
    alt 실패
        API->>DB: 실패 횟수 +1 (5회 → 30분 잠금), 접속기록 저장
        API-->>B: 401 ProblemDetail (아이디/비번 중 무엇이 틀렸는지 구분하지 않음)
    else 성공
        API->>R: auth:session:{sid} 저장 (RT 해시)
        API->>DB: 실패 횟수 초기화, 최종 로그인 시각, 접속기록 저장
        API-->>B: 201 + Set-Cookie(MIRAE_AT, MIRAE_RT)
    end

    B->>F: GET /products (쿠키 자동 전송)
    F->>F: AT 서명/만료 검증
    F->>R: blacklist / session 존재 확인
    alt AT 만료 & RT 유효
        F->>R: RT 해시 비교 → 회전(새 RT 저장, 구 RT 폐기)
        F-->>B: 새 쿠키 발급 후 요청 계속 처리
    else 둘 다 무효
        F-->>B: 화면 요청 → 302 /login, API 요청 → 401 ProblemDetail
    end

    B->>API: DELETE /api/v1/auth/sessions/current
    API->>R: session 삭제, AT jti 블랙리스트 등록
    API-->>B: 204 + 쿠키 삭제
```

### 4.5 Refresh Token 재사용 탐지
- 이미 회전되어 폐기된 RT가 다시 들어오면 **탈취로 간주하고 해당 사용자의 모든 세션을 종료**한 뒤 감사 로그를 남긴다.
- T01-05 구현:
  - RT 형식 `{세션ID}.{256bit 난수}` — Access Token 이 없거나 만료돼도 세션을 찾을 수 있게. Redis 에는 SHA-256 해시만
  - 세션 Hash 에 `rtHash`(현재)·`prevRtHash`(직전)·`rotatedAt` 보관, 비교·교체를 **Lua 스크립트로 원자 처리** (동시 재발급이 둘 다 통과하는 경쟁 상태 방지)
  - 직전 RT 가 **유예 10초 안**에 오면 여러 탭·동시 요청으로 보고 Access Token 만 재발급 (`mirae.auth.refresh-grace-period`), 그 뒤에 오면 재사용 → 전체 세션 종료 + 쿠키 삭제
  - 재발급은 인증 필터가 모든 요청에서 자동 처리 (만료 AT + 유효 RT → 새 쿠키 2개). `PUT /api/v1/auth/sessions/current` 는 유효 확인용 204
  - 위조 AT(서명 불일치)는 재발급하지 않는다 → JWT 시크릿 교체 시 모든 로그인이 끊긴다 (06 문서 안내와 일치)
  - 접속기록 `TOKEN_REUSE` 저장 — T01-08 ✅

### 4.6 최초 관리자 계정
- 코드/SQL에 기본 비밀번호를 넣지 않는다.
- 최초 기동 시 관리자 계정이 없을 때만 환경변수 `MIRAE_INIT_ADMIN_LOGIN_ID`, `MIRAE_INIT_ADMIN_PASSWORD` 로 생성하고 `must_change_password=true` 로 설정 → **첫 로그인 시 비밀번호 변경 강제**. 생성 후 환경변수 제거를 안내한다.
- T01-07 구현 (`domain/user/service/InitialAdminBootstrap`): 관리자 수는 상태 무관(비활성 포함)으로 센다 / 값이 아이디 형식·비밀번호 규칙에 어긋나면 **기동 중단** / 값이 없으면 경고만 / 관리자가 있는데 값이 남아 있으면 "지우세요" 경고 / 비밀번호는 로그·오류 메시지에 남기지 않음

---

## 5. 오류 응답 설계 (ProblemDetail)

```json
{
  "type": "/problems/product-code-duplicated",
  "title": "상품코드 중복",
  "status": 409,
  "detail": "이미 사용 중인 상품코드입니다: PRM-001",
  "instance": "/api/v1/products",
  "code": "PRODUCT_CODE_DUPLICATED",
  "timestamp": "2026-11-27T10:15:30+09:00",
  "errors": []
}
```

| 상태 | 사용 상황 | 예시 code |
|---|---|---|
| 400 | 입력 검증 실패, 업무상 잘못된 요청 | `INVALID_INPUT` (`errors`에 필드별 사유) |
| 401 | 미인증, 토큰 만료, 로그인 실패 | `UNAUTHORIZED`, `LOGIN_FAILED`, `ACCOUNT_LOCKED` |
| 403 | 권한 없음, CSRF 실패, 비밀번호 변경 필요 | `ACCESS_DENIED`, `PASSWORD_CHANGE_REQUIRED` |
| 404 | 대상 없음, 없는 URL | `PRODUCT_NOT_FOUND`, `RESOURCE_NOT_FOUND`(공통) |
| 405 | 지원하지 않는 HTTP 메서드 | `METHOD_NOT_ALLOWED` |
| 409 | 중복, 상태 충돌, 재고 부족 | `PRODUCT_CODE_DUPLICATED`, `INSUFFICIENT_STOCK`, `INVALID_ORDER_STATUS`, `DUPLICATE_RESOURCE`(공통: DB 유일 제약 위반 `DuplicateKeyException` 안전망, T00-04) |
| 415 | 지원하지 않는 Content-Type | `UNSUPPORTED_MEDIA_TYPE` |
| 500 | 예상하지 못한 오류 | `INTERNAL_ERROR` (상세 메시지/스택트레이스 **비노출**, 서버 로그에만 기록) |

### 5.1 필드 규칙 (T00-03 구현)
- `type` = `/problems/` + 코드 이름의 소문자 kebab-case (`ErrorCode#getType`)
- `instance` = 요청 경로 (**쿼리스트링 제외** — 검색어 등 개인정보 노출 방지)
- `timestamp` = ISO-8601 오프셋 포함, 초 단위
- `errors` = 항상 포함(없으면 `[]`). 항목은 `{ "field", "reason" }` 만 — **입력값(rejectedValue)은 넣지 않는다** (비밀번호 원문 노출 방지)
- Spring MVC 표준 예외(JSON 형식 오류, 타입 불일치, 파라미터 누락 등)는 상태 코드는 유지하고 `detail` 은 공통 한글 문구로 교체 (파서 내부 메시지·입력값 비노출)
- 도메인 오류 코드는 각 도메인 task 에서 `ErrorCode` 에 추가한다. 프론트엔드는 문구가 아닌 `code` 로 분기한다.

### 5.2 처리 경로
| 오류 발생 위치 | 처리 주체 | 응답 |
|---|---|---|
| `@RestController`(API) 안 | `GlobalExceptionHandler` (`@RestControllerAdvice(annotations = RestController.class)`) | ProblemDetail |
| 컨트롤러 밖 (없는 URL, 405, 필터 예외) / 화면 컨트롤러 | 서블릿 error dispatch → `GlobalErrorController` (`/error`) | 원래 경로가 `/api/` 로 시작하면 ProblemDetail, 그 외는 `templates/error/4xx.html`, `5xx.html` |
| Spring Security 인증·인가 예외 | `GlobalExceptionHandler` 가 다시 던짐 → Security 필터 → `SecurityErrorHandler` (T01-04) | API: 401 `UNAUTHORIZED` / 403 `ACCESS_DENIED` ProblemDetail, 화면: 로그인 화면 이동 / 403 오류 페이지 |

- API/화면 구분을 Accept 헤더가 아닌 **경로**로 하는 이유: API 는 브라우저로 열어도 항상 같은 JSON 형식이어야 프론트엔드·검토자가 예측하기 쉽다.
- `server.error.include-*` 는 모두 `never`, Whitelabel 비활성 (ISMS W-6)

---

## 6. 화면 구성 원칙

- 공통 레이아웃: 상단 바(회사명, 사용자, 로그아웃) + 좌측 메뉴 + 본문. `th:replace` 프래그먼트 방식 (레이아웃 라이브러리 미사용) — T00-06 구현: `templates/fragments/layout.html` (`head(title)`, `topbar`, `sidebar(active)`, `scripts`). 아직 없는 화면의 메뉴는 "준비 중" 표시, 화면 task 에서 링크로 전환
- 메뉴는 `sec:authorize` 로 권한별 노출 (단, **실제 통제는 서버 API 권한 검사**)
- 공통 JS `static/js/common/api.js`
  - fetch 래퍼: JSON 직렬화, CSRF 헤더 자동 첨부, ProblemDetail 파싱 후 공통 알림 표시
  - 401 응답 시 로그인 화면으로 이동
  - T00-06 구현: `api.get/post/put/patch/delete(url, body?, { query, silent, timeout })` → 성공 시 본문, 실패 시 `api.ApiError`(`status`, `code`, `title`, `detail`, `errors[]`). `silent: true` 면 공통 알림 없이 화면에서 처리. 15초 시간 초과, 네트워크 오류 안내
- 공통 알림 `static/js/common/notify.js`: `notify.success|info|error(message, title?)` — `textContent` 출력(XSS 방지), 최대 3개, 오류는 `role="alert"`
- 보안 헤더 (T00-06, `SecurityConfig`): CSP `default-src 'self'` 계열(인라인 스크립트·스타일 금지, `frame-ancestors 'none'`), `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: same-origin`, `Permissions-Policy`
- 공통 CSS: 자체 경량 CSS (외부 CDN 미사용). 화면 라이브러리 도입은 승인 후

---

## 7. 프로파일 / 설정

| 프로파일 | 용도 | 특징 |
|---|---|---|
| `local` | 개발 (localhost) | IntelliJ `MiraeApplication` 실행 / `./gradlew bootRun` → 앱이 개발용 embedded PostgreSQL 18(`127.0.0.1:15432`, 데이터 `~/.mirae/dev-pgdata`)을 자동 기동·종료(`LocalDevDatabaseConfig`) + 로컬 Redis, 쿠키 Secure=false |
| `test` | 자동 테스트 | 별도 프로파일 파일 없이 local 설정 위에 `@UseEmbeddedPostgres` 가 테스트 전용 embedded PostgreSQL(랜덤 포트, 임시 데이터)로 접속 정보를 덮어씀, Redis Mock |
| `prod` | 개인 PC 운영 | 비밀 값 모두 환경변수, 로그 파일 롤링, 쿠키 Secure(HTTPS 시), 오류 상세 비노출 |

- 비밀 값 주입: `application-prod.yml` 은 `${MIRAE_DB_PASSWORD}` 처럼 **참조만** 작성.
  실제 값은 저장소 밖 `~/.mirae/mirae.env` (권한 600) → 실행 스크립트에서 환경변수로 로드.
- `spring.config.import=optional:file:${user.home}/.mirae/application-secret.yml` 방식도 허용 (저장소 밖 파일).
- **local 프로파일 (T00-05 구현)**: `spring.config.import=optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]` 로 (`[encoding=utf-8]` 필수 — Boot 는 .properties 를 기본 ISO-8859-1 로 읽어 한글이 깨짐, T01-07 보완) 같은 비밀 값 파일을 앱이 직접 읽는다 → IntelliJ 실행 구성에 환경변수 설정 불필요. OS 환경변수가 있으면 환경변수 우선.
