# M01. 인증 / 계정

| 항목 | 내용 |
|---|---|
| 화면 | `/login` 로그인, `/my/password` 비밀번호 변경 |
| 권한 | 로그인 화면: 누구나 / 비밀번호 변경: 로그인 사용자 |
| 관련 Task | T01-01 ~ T01-08 (로그인 화면은 T01-04, 비밀번호 변경 화면은 T01-06), **T11-01 서버 세션 로그인 전환** (2026-12-16 — JWT·Redis 삭제) |
| 관련 문서 | `02-architecture.md` 4장(인증 흐름), `05-security-isms.md` 1장 |

## 1. 화면 구성

### 로그인 (`/login`)
```
┌───────────────────────────────┐
│      미래미용마트 ERP          │
│  아이디   [______________]     │
│  비밀번호 [______________]     │
│           [   로그인   ]       │
│  ⚠ 아이디 또는 비밀번호가        │
│    올바르지 않습니다.           │
└───────────────────────────────┘
```
- 엔터 키로 로그인, 실패 시 비밀번호 칸만 비우고 포커스
- 잠금 시: "로그인에 여러 번 실패해 계정이 잠겼습니다. 30분 뒤 다시 시도하거나 관리자에게 잠금 해제를 요청하세요." (`ACCOUNT_LOCKED`)
- **실패 횟수(예: 3/5)는 표시하지 않는다** — 없는 아이디에는 횟수를 보여 줄 수 없어 계정 존재 여부가 드러나기 때문 (ISMS A-5, T01-03 사용자 승인 2026-12-01)
- 로그인 성공 → `must_change_password` 면 `/my/password`, 아니면 `/dashboard`

### 비밀번호 변경 (`/my/password`)
- 현재 비밀번호 / 새 비밀번호 / 새 비밀번호 확인
- 입력 중 규칙 충족 여부 실시간 표시 (8자 3종 / 10자 2종)

## 2. 기능 목록

| ID | 기능 | 업무 규칙 |
|---|---|---|
| F-AUTH-01 | 로그인 | BCrypt 비교, 실패 메시지 일원화, 성공 시 **새 서버 세션**(이전 세션 삭제 — 세션 고정 방지) + 세션 쿠키 `MIRAE_SID`, 동시 로그인 2개 초과 시 가장 오래된 세션 종료, 실패 횟수 초기화, `last_login_at` 갱신 |
| F-AUTH-02 | 로그인 실패 잠금 | 연속 5회 실패 → `LOCKED`, `locked_until = now + 30분`, 경과 후 로그인 시 자동 해제. IP당 분당 20회 초과 요청은 429 대신 401 + 지연(정보 노출 최소화) |
| F-AUTH-03 | 세션 만료 | 유휴 30분(요청마다 연장)·로그인 후 12시간(계속 써도) 지나면 세션 종료 → 화면은 로그인 화면, API 는 401 (T11-01 — 이전 "토큰 재발급" 은 세션 방식에서 필요 없어 삭제) |
| F-AUTH-04 | 로그아웃 | DB 세션 삭제(같은 쿠키는 바로 401), 세션 쿠키 만료, 접속기록 `LOGOUT` |
| F-AUTH-05 | 비밀번호 변경 | 현재 비밀번호 확인, 정책 검증, 현재와 동일 금지, 변경 후 **다른 세션 모두 종료** |
| F-AUTH-06 | 최초 로그인 변경 강제 | `must_change_password=true` 이면 비밀번호 변경/로그아웃/내정보 외 API 403 `PASSWORD_CHANGE_REQUIRED` |
| F-AUTH-07 | 초기 관리자 생성 | 관리자 0명일 때만 환경변수로 생성, 로그에 비밀번호 미출력 |
| F-AUTH-08 | 접속기록 | 성공/실패/잠금/로그아웃 → `login_history` |

## 3. API 상세

### POST `/api/v1/auth/sessions` — 로그인
```json
// 요청
{ "loginId": "admin", "password": "********" }
```
```http
HTTP/1.1 201 Created
Location: /api/v1/auth/sessions/current
Set-Cookie: MIRAE_SID=...; Path=/; HttpOnly; SameSite=Strict
Set-Cookie: XSRF-TOKEN=; Max-Age=0; ...   (CSRF 토큰 폐기 — 다음 화면에서 새 토큰)

{ "userId": 1, "userName": "최대표", "role": "ADMIN", "mustChangePassword": false }
```
| 오류 | 상황 |
|---|---|
| 400 `INVALID_INPUT` | 아이디/비밀번호 누락, 길이 초과 |
| 401 `LOGIN_FAILED` | 아이디 없음 또는 비밀번호 불일치 (구분하지 않음) |
| 401 `ACCOUNT_LOCKED` | 잠금 상태 (남은 시간은 노출하지 않거나 분 단위만) |
| 401 `ACCOUNT_DISABLED` | 비활성 계정 — 보안상 `LOGIN_FAILED` 와 동일 메시지 사용 |

### DELETE `/api/v1/auth/sessions/current` — 로그아웃 → 204 + 세션 쿠키 만료
- 화면의 [로그아웃] 은 폼 `POST /logout` → 로그인 화면(`/login?logout`) — 처리는 같다 (세션 삭제 + 접속기록)
- (T11-01 삭제) `PUT /api/v1/auth/sessions/current` 토큰 재발급 — 세션 방식은 요청마다 세션이 연장돼 필요 없음

### PUT `/api/v1/users/me/password` — 비밀번호 변경
```json
{ "currentPassword": "...", "newPassword": "...", "newPasswordConfirm": "..." }
```
→ 204 (지금 세션의 로그인 사용자에서 변경 필요 표시 해제 — 같은 쿠키로 바로 다른 화면 이용) / 400 `PASSWORD_POLICY_VIOLATION`(위반 항목 `errors[]`), 400 `PASSWORD_CONFIRM_MISMATCH`, 400 `CURRENT_PASSWORD_MISMATCH`, 400 `PASSWORD_REUSED`(현재·최근 2개)
- **T01-06 변경**: `CURRENT_PASSWORD_MISMATCH` 는 401 → **400**. 화면 공통 JS(api.js)가 401 을 "로그인 필요"로 보고 로그인 화면으로 보내기 때문에, 현재 비밀번호를 잘못 입력했다고 로그아웃되지 않게 함
- 성공 시 지금 쓰는 세션을 뺀 **다른 세션은 모두 종료**

### GET `/api/v1/users/me` — 내 정보 → 200 `{userId, loginId, userName, role, mustChangePassword, passwordExpired}`
- `passwordExpired`: 마지막 변경 후 90일 경과(또는 변경 이력 없음) → 변경 권고 문구 (강제 아님)

### 비밀번호 변경 강제 (F-AUTH-06, T01-06)
- `must_change_password` 를 세션의 로그인 사용자(`LoginUser`)에 담는다 → 세션 동안 유지, 변경하면 지금 세션에서 해제 (T11-01)
- 변경 전에는 비밀번호 변경 화면·API, 내 정보, 로그아웃, 정적 파일만 허용 — 그 밖의 API 는 403 `PASSWORD_CHANGE_REQUIRED`, 화면은 `/my/password` 로 이동 (`PasswordChangeRequiredFilter`)

## 4. 테스트 시나리오

| # | 시나리오 | 기대 결과 |
|---|---|---|
| 1 | 올바른 계정 로그인 | 201, 세션 쿠키 `MIRAE_SID`(HttpOnly·SameSite=Strict), DB 세션 생성(비밀번호·해시 없음), 실패횟수 0 |
| 2 | 비밀번호 틀림 | 401 `LOGIN_FAILED`, 실패횟수 +1, 접속기록 `LOGIN_FAIL` |
| 3 | 없는 아이디 | 401 `LOGIN_FAILED` (2번과 **동일 메시지**) |
| 4 | 5회 연속 실패 | 5번째에 `LOCKED`, 이후 올바른 비밀번호도 401 `ACCOUNT_LOCKED` |
| 5 | 잠금 30분 경과 후 | 로그인 성공, 잠금 해제 |
| 6 | 이미 세션이 있는 브라우저로 다시 로그인 | 새 세션 ID, 이전 세션 삭제 (세션 고정 방지) |
| 7 | 같은 계정 3번째 로그인 | 가장 오래된 세션만 401, 나머지 2개 유지 |
| 8 | 로그아웃 후 같은 쿠키로 API 호출 | 401 (DB 세션 없음) |
| 9 | 31분 무활동 후 요청 / 로그인 후 12시간 지난 요청 | 401 / 로그인 화면 이동 |
| 10 | 비밀번호 정책 위반 (`abc12345`) | 400 `PASSWORD_POLICY_VIOLATION` |
| 11 | `must_change_password` 상태에서 상품 API 호출 | 403 `PASSWORD_CHANGE_REQUIRED` |
| 12 | CSRF 헤더 없이 POST | 403 |
| 13 | 로그 출력·세션 속성에 비밀번호/해시 미포함 | 로그 캡처 검증, 세션 속성 바이트에 없음 (`LoginFlowIntegrationTest`) |
