# 05. 보안 설계 및 ISMS 체크리스트

> ISMS-P 인증기준 중 **1인 기업 개인 PC 운영 ERP**에 적용되는 기술적 통제를 개발 항목으로 옮긴 것이다.
> 각 항목은 구현 task와 연결되며, 완료 시 ✅ 로 갱신한다.

## 1. 인증 및 접근 통제 (ISMS 2.5 인증 및 권한관리)

| # | 통제 항목 | 구현 방법 | Task | 상태 |
|---|---|---|---|:-:|
| A-1 | 사용자 계정 고유 식별 | 공용 계정 금지, `login_id` 유일(UNIQUE + 형식 CHECK `^[a-z0-9]{4,20}$`), 계정별 역할 부여 — 스키마 T01-01 (`UserSchemaTest`) | T01-01 | ✅ |
| A-2 | 비밀번호 작성 규칙 | **영문·숫자·특수문자 중 3종 8자 이상 또는 2종 10자 이상**, 아이디 포함 금지, 동일문자 3회 연속 금지, 공백 제외 ASCII·최대 64자 — `PasswordPolicy` (`PasswordPolicyTest`). 적용은 비밀번호 설정 기능(T01-06, T02-02) | T01-01 | ✅ |
| A-3 | 비밀번호 안전한 저장 | BCrypt(12) 일방향 해시 `{bcrypt}$2a$12$...`, 평문(`{noop}`) 미허용, 평문 로그/응답 금지(`AppUser.toString()` 해시 가림) — `SecurityConfig#passwordEncoder` (`PasswordEncoderTest`) | T01-01 | ✅ |
| A-4 | 로그인 실패 제한 | 5회 연속 실패 시 30분 잠금, 관리자 해제, 접속기록 저장(T01-08) — 잠금·자동 해제 T01-03 구현(`recordLoginFailure` 한 문장 원자 처리, 실패 기록은 롤백 안 함 `LoginFlowIntegrationTest`), 관리자 해제 T02-02 ✅(`PATCH {"status":"ACTIVE"}` — 실패 횟수·잠금 시각 초기화, `UserAdminIntegrationTest` 잠금 해제 후 로그인) | T01-03 | ✅ |
| A-5 | 실패 메시지 일원화 | "아이디 또는 비밀번호가 올바르지 않습니다" (계정 존재 여부 노출 금지) — 없는 아이디·비밀번호 불일치·비활성·요청 과다 모두 `LOGIN_FAILED`, 없는 아이디도 가짜 해시 비교로 응답 시간 맞춤, 실패 횟수 미표시 | T01-03 | ✅ |
| A-6 | 최초/초기화 비밀번호 변경 강제 | `must_change_password` → 변경 전 다른 기능 403 — T01-06: AT `pwc` 클레임·세션 표시, `PasswordChangeRequiredFilter`(API 403 `PASSWORD_CHANGE_REQUIRED`, 화면 `/my/password` 이동) | T01-06 | ✅ |
| A-7 | 비밀번호 주기적 변경 | 90일 경과 시 로그인 후 변경 안내(권고), 직전 비밀번호 재사용 금지 — T01-06: 내 정보 `passwordExpired` 로 변경 화면에 권고 문구, 현재+최근 2개 재사용 금지(`password_history` 2개 유지), 변경 시 다른 세션 종료 | T01-06 | ✅ |
| A-8 | 세션 타임아웃 | 유휴 30분 자동 로그아웃, 절대 12시간 — T11-01(서버 세션): 세션 `maxInactiveInterval` 30분(요청마다 연장, Spring Session), 로그인 후 12시간이면 세션 삭제(`AbsoluteSessionTimeoutFilter`), DB 시각을 앞당겨 검증(`SessionLifecycleIntegrationTest`) | T01-05 → T11-01 | ✅ |
| A-9 | 동시 접속 제한 | 사용자당 최대 2세션, 초과 시 오래된 세션 종료 — T11-01: 로그인 시 사용자 색인(사용자 ID)으로 세션을 찾아 가장 오래된 것부터 삭제(`LoginSessionManager.start`, `SessionLifecycleIntegrationTest#thirdLoginEvictsOldest`) | T01-05 → T11-01 | ✅ |
| A-10 | 최소 권한 | ADMIN/USER 권한 매트릭스, API 단위 `@PreAuthorize` + URL 규칙 — T01-04: URL 규칙(관리자 화면·사용자 관리 API = ADMIN, 내 정보 = 로그인 사용자) + `@EnableMethodSecurity`, 기능별 `@PreAuthorize` 는 각 API task 에서 (`SecurityRulesIntegrationTest`). T03-01: 상품 메뉴 변경 요청(POST·PUT·PATCH·DELETE `/api/v1/product-categories/**`, `/api/v1/products/**`) URL 규칙 ADMIN + `@PreAuthorize` 이중 방어 — URL 규칙이 없으면 권한 없는 사용자가 403 대신 입력 검증 400 을 받는 문제 차단(S-042). T04-02: 거래처 비활성·삭제(PATCH·DELETE `/api/v1/customers/**`) URL 규칙 ADMIN + `@PreAuthorize` (조회·등록·수정은 로그인 사용자). T06-03: 판매 취소는 일반 사용자면 본인 등록 건만 — 본문 값에 따른 권한이라 서비스가 403 (`SalesOrderCommandService.changeStatus`, 통합 테스트) | T01-04, T03-01, T04-02, T06-03 | ✅ |
| A-11 | 기본/초기 계정 관리 | 하드코딩 기본 계정 없음, 환경변수로 1회 생성 — `InitialAdminBootstrap`(T01-07): 관리자 0명일 때만, 비밀번호 규칙 위반 시 기동 중단, 첫 로그인 때 변경 강제, 생성 후 값 삭제 안내 | T01-07 | ✅ |
| A-12 | 퇴사/미사용 계정 | `DISABLED` 상태, 90일 미접속 계정 대시보드 경고 — T02-02 ✅: 비활성화(`PATCH {"status":"DISABLED"}`, 세션 즉시 종료, 마지막 관리자·본인 불가), 미접속 조회(`GET /api/v1/users?inactiveDays=90`, T02-01). 화면 경고는 T02-03 | T02-02 | ✅ |

## 2. 웹 애플리케이션 보안 (ISMS 2.10 시스템 및 서비스 보안관리)

| # | 위협 | 대응 | Task | 상태 |
|---|---|---|---|:-:|
| W-1 | SQL Injection | MyBatis `#{}` 만 사용, `${}` 금지(정렬은 화이트리스트) — 코드 리뷰 체크 | 전 task | ⬜ |
| W-2 | XSS | Thymeleaf `th:text` 자동 이스케이프, `th:utext` 금지, JS에서 `innerHTML` 대신 `textContent` — T00-06 부터 `TemplateSecurityRulesTest` 가 빌드 시 검사(`th:utext`, 인라인 스크립트·이벤트 속성, `innerHTML`·`eval`), CSP 로 인라인 스크립트 실행 차단 | 전 task | ⬜ |
| W-3 | CSRF | Spring Security CSRF + `SameSite=Strict` 쿠키 — T01-04: 토큰은 `XSRF-TOKEN` 쿠키(HttpOnly·SameSite=Strict — T11-01 세션 로그인에서도 쿠키 저장소 유지, 로그인 화면에 세션 없음) + 화면 meta → `X-XSRF-TOKEN` 헤더. 2026-12-02 버그 수정: 요청마다 토큰 교체 → 로그인 성공 시에만 교체(토큰 고정 방어 유지). 실제 서버로 검증(`CsrfRealServerIntegrationTest`) | T01-04 | ✅ |
| W-4 | 세션 탈취 | T11-01(서버 세션, 이전 T01-05 JWT 회전·재사용 탐지 대체): 세션 쿠키 `MIRAE_SID` HttpOnly·SameSite=Strict·세션 쿠키(`AuthConfig#sessionCookieSerializer`), 로그인 시 새 세션 ID(세션 고정 방지), 로그아웃·강제 종료 시 DB 세션 즉시 삭제, 세션 속성에 비밀번호·해시 없음. 세션 ID 는 DB 에 원문 저장(127.0.0.1 전용 DB·앱 계정만 — 2026-12-16 승인) | T01-05 → T11-01 | ✅ |
| W-5 | 클릭재킹 등 | 보안 헤더: `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'self'`(+ script/style/connect 'self', `frame-ancestors 'none'` 등), `Referrer-Policy: same-origin`, `Permissions-Policy` — 화면·API·정적·오류 응답 전부 (`SecurityHeadersTest`, `ErrorDispatchIntegrationTest`) | T00-06 | ✅ | ⬜ |
| W-6 | 오류 정보 노출 | ProblemDetail에 스택트레이스/SQL/예외 메시지 미노출(500은 일반 문구, 원인은 서버 로그만), 표준 예외 detail 공통 문구 교체, `errors[]`에 입력값 미포함, `server.error.include-*=never`, Whitelabel 비활성, 오류 페이지 주석은 파서 주석 | T00-03 | ✅ |
| W-7 | 입력 검증 | Bean Validation(`@Valid`) — 길이/형식/범위, 서버측 금액 재계산 — T06-01: 판매 등록은 요청에 금액 필드가 없고 금액·합계·공급가액·세액을 서버가 계산(조작 금액 무시 통합 테스트), DB CHECK 이중 방어, 단가 직접 변경은 기록(애플리케이션 로그 + T08-01 감사 로그 `priceOverrides`) | 전 task | ⬜ |
| W-8 | 권한 우회(IDOR) | 모든 단건 API에서 권한/소유 검증 (USER 취소는 본인 등록 건만) | 각 task | ⬜ |
| W-9 | 관리 엔드포인트 노출 | actuator는 `health` 만, 127.0.0.1 바인딩 | T00-02 | ✅ |
| W-10 | 외부 스크립트 공급망 | 외부 CDN 미사용, 정적 파일 자체 호스팅, CSP 로 외부 스크립트 차단 — 템플릿·CSS 외부 주소 빌드 검사(`TemplateSecurityRulesTest`) | T00-06 | ✅ |
| W-11 | 대량 요청(무차별 대입) | 로그인 IP당 분당 요청 제한(20회 초과 시 1초 지연 + `LOGIN_FAILED`, `remoteAddr` 만 사용 — `X-Forwarded-For` 불신). T11-01 에서 Redis 카운터 → 앱 메모리(`LoginRateLimiter`, 서버 1대) | T01-03 → T11-01 | ✅ |

## 3. 개인정보 보호 (ISMS-P 3. 개인정보 처리단계별 요구사항)

| # | 항목 | 대응 | Task | 상태 |
|---|---|---|---|:-:|
| P-1 | 개인정보 최소 수집 | 거래처는 상호·대표자명·사업장 연락처·주소만 수집 (주민번호 등 고유식별정보 **수집 금지**) — V4 `customer` 에 해당 칼럼 자체가 없음, 요청 DTO 도 그 필드만 받음 (`CustomerCreateRequest`). 수금(T09-01)은 계좌번호·카드번호 칼럼 없이 방법 구분만 (`receipt.method`), 메모에 금융정보 입력 금지 안내 | T04-01, T09-01 | ✅ |
| P-2 | 화면 마스킹 | 목록·로그에서 휴대폰 `010-****-5678`, 상세 원문은 권한자만 — T04-01: 목록은 대표자명·휴대폰 마스킹, 상세는 휴대폰 마스킹, 원문은 `?unmask=true`(로그인 사용자, 2026-12-03 결정)로만 + 조회 기록(애플리케이션 로그, T08-01 에서 audit_log), 원문 담는 record 의 `toString` 마스킹 (`Masking`, `CustomerIntegrationTest`). T06-05: 거래명세서는 그 거래처에 전달하는 문서라 공급받는자 대표자명 원문 인쇄(휴대폰 제외, 2026-12-08 결정) + 조회 기록 `거래명세서 거래처 정보 조회`(원문 미기록). T08-01: 두 원문 조회 모두 감사 로그 `VIEW_PERSONAL_INFO`(별도 트랜잭션, 기록 실패 시 원문 미제공, 원문 미기록) | T04-01, T06-05, T08-01 | ✅ |
| P-3 | 다운로드 통제 | CSV 다운로드 시 사유·일시 감사 로그, 개인정보 컬럼 마스킹 기본 — T09-04: 공통 규칙(M09 1.4 — 사유 필수, 별도 트랜잭션 기록 실패 시 파일 없음, 수식 주입 방지, 캐시 금지, POST·CSRF) + 판매 목록 CSV / T09-04b: 상품(매입가 칸은 관리자만)·거래처(대표자명·휴대폰 마스킹 값만, 주소·메모 제외) CSV | T09-04, T09-04b | ✅ |
| P-4 | 파기 | 비활성 후 보관기간 경과 거래처 개인정보 파기(익명화) 절차 문서화 | Phase 9 | ⬜ |

## 4. 로그 및 모니터링 (ISMS 2.9.4 로그 및 접속기록 관리)

| # | 항목 | 대응 | Task | 상태 |
|---|---|---|---|:-:|
| L-1 | 접속기록 | 로그인/로그아웃/실패/잠금: 계정, 일시, 접속지(IP), 수행업무 — **1년 이상 보관** — T01-08: `LoginHistoryRecorder`(별도 트랜잭션) 가 LOGIN_SUCCESS·LOGIN_FAIL(사유)·ACCOUNT_LOCKED·LOGOUT 을(T11-01 에서 TOKEN_REUSE 제거) `login_history` 에 IP·브라우저와 저장, 앱 계정 수정·삭제 불가(L-3). 보관기간 정리 스크립트·조회 화면은 T08 | T01-08 | ✅ |
| L-2 | 감사 로그 | 등록/수정/삭제/권한변경/재고조정/다운로드 기록 — T08-01(1부): `audit_log` + `AuditLogger`(변경은 업무와 같은 트랜잭션, 원문 조회는 별도 트랜잭션), 사용자 관리·본인 비밀번호 변경·개인정보 원문 조회·판매에 적용 (규칙 M09 1.1). T08-01b(2부): 카테고리·상품·옵션(매입가·판매가 전·후)·거래처(대표자명·휴대폰 마스킹) 변경, 재고 입고(`CREATE`)·조정(`ADJUST`, 사유·재고 전→후). T09-01: 수금 등록·삭제(`RECEIPT`). 조회: 관리자 화면 `/admin/audit-logs`(T08-02 — 기간 최대 3개월, 수정·삭제 기능 없음, API 는 URL 규칙으로도 ADMIN). 남음: 다운로드(T09-04 — 기능과 함께) | T08-01, T08-01b, T08-02 | ✅ |
| L-3 | 로그 위변조 방지 | 앱 DB 계정은 로그 테이블 INSERT/SELECT만 권한(`login_history` ✅ T01-01 — `UPDATE`·`DELETE` 회수, `UserSchemaTest`), 재고 원장 `inventory_transaction` 도 같은 방식 ✅ T05-01 (`InventorySchemaTest`), 감사 로그 `audit_log` ✅ T08-01 (`AuditSchemaTest`), 백업 시 함께 보관(T08-03) | T08-01 | ✅ |
| L-4 | 민감정보 로그 금지 | 비밀번호·토큰·쿠키 로그 출력 금지, 개인정보 마스킹 | 전 task | ⬜ |
| L-5 | 접속기록 점검 | 관리자 화면에서 월 1회 이상 점검 (비정상 실패 다수 강조 표시) — T08-02b: `/admin/login-histories` (기본 최근 30일·최대 3개월, 기간·아이디·이벤트·IP), 위쪽 **반복 실패 계정**(기간 안 실패 ≥ 잠금 기준, 실패 수·IP 수·잠금 여부)(T11-01 에서 토큰 재사용 경고 삭제), 실패·잠금 줄 강조, 없는 아이디 시도는 아이디 마스킹, ADMIN 전용(URL 규칙 + `@PreAuthorize`). 남음: 점검 수행 기록 방식(T08-03 운영 가이드) | T08-02b | ✅ |

## 5. 암호화 및 비밀 관리 (ISMS 2.7 암호화 적용)

| # | 항목 | 대응 | Task | 상태 |
|---|---|---|---|:-:|
| C-1 | 비밀 값 저장소 반입 금지 | `.gitignore` 에 `.env`, `*secret*`, `application-secret.yml` 등록, 커밋 전 diff 확인 | T00-01 | ✅ |
| C-2 | 비밀 값 주입 | 환경변수 / 저장소 밖 파일(`~/.mirae/`, 권한 600). local 은 앱이 `~/.mirae/mirae.env` 를 import(T00-05), prod 는 기본값 없는 `${MIRAE_*}` 참조(T00-04/05, 테스트로 고정) — 실행 스크립트는 T08-03 | T00-02 | ⬜ |
| C-3 | JWT 시크릿 | **해당 없음** — T11-01 에서 JWT 를 쓰지 않는 서버 세션 로그인으로 바꿔 서명 키가 없다 (`MIRAE_JWT_SECRET` 불필요, T01-02 기록은 작업 기록에) | T01-02 → T11-01 | ➖ |
| C-4 | 전송 구간 암호화 | 로컬(127.0.0.1) 전용은 루프백이라 네트워크 미경유. **LAN/외부 접속 허용 시 HTTPS 필수**(`server.ssl` + 인증서) | T08-03 | ⬜ |
| C-5 | 저장 매체 암호화 | 운영 PC 디스크 암호화(macOS FileVault / Windows BitLocker), 백업 파일 암호화 | T08-03 | ⬜ |

## 6. 운영 보안 (ISMS 2.6 / 2.9 / 2.12)

| # | 항목 | 대응 | Task |
|---|---|---|---|
| O-1 | 서비스 바인딩 | 앱·PostgreSQL 모두 127.0.0.1, 방화벽 활성화 (Redis 는 T11-02 에서 삭제) | T08-03 |
| O-2 | Redis 인증 | **해당 없음** — T11-02 에서 Redis 삭제 (2026-12-16 승인) | T08-03 → T11-02 |
| O-3 | DB 계정 분리 | superuser 는 관리용(Homebrew 설치 시 이름은 macOS 사용자명), 마이그레이션은 `mirae_owner`, 앱 런타임은 `mirae_app`(DML만) — ✅ T00-04 구현·테스트(`FlywayMigrationTest`). 운영 DB 는 `pg_hba.conf` 의 `trust` → `scram-sha-256` 변경 필수(T08-03) | T00-04 |
| O-4 | 백업/복구 | 일 1회 자동 백업, 30일 보관, 월 1회 복구 테스트 | T08-03 |
| O-5 | 패치 관리 | 의존성 취약점 점검(분기 1회), OS·JDK·DB 보안 업데이트 | 운영 |
| O-6 | PC 보안 | 화면 잠금(5분), OS 계정 비밀번호, 백신 | 운영 |

---

## 코드 리뷰 보안 체크 (모든 task 공통)

- [ ] `${}` 사용 없음 (MyBatis XML 검색)
- [ ] `th:utext`, `innerHTML` 에 사용자 입력 없음
- [ ] 비밀 값/개인정보가 코드, 테스트 데이터, 로그에 없음
- [ ] 새 API에 권한 규칙 지정됨 (`@PreAuthorize` 또는 SecurityConfig)
- [ ] 오류 응답이 내부 정보를 노출하지 않음
- [ ] 입력 검증(`@Valid`)과 서버측 재계산 적용
