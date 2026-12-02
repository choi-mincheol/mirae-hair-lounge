# M02. 사용자 관리 (관리자 전용)

| 항목 | 내용 |
|---|---|
| 화면 | `/admin/users` |
| 권한 | ADMIN |
| 관련 Task | T02-01 ~ T02-03 |

## 1. 화면 구성
```
[사용자 관리]                                   [+ 사용자 등록]
검색: [이름/아이디____] 역할[전체▼] 상태[전체▼]  [조회]
┌────┬────────┬────────┬──────┬──────┬────────────┬──────────────┐
│ No │ 아이디 │ 이름   │ 역할 │ 상태 │ 최종 로그인 │ 관리          │
├────┼────────┼────────┼──────┼──────┼────────────┼──────────────┤
│ 1  │ admin  │ 최대표 │ 관리자│ 정상 │ 11-27 09:10│ [수정]        │
│ 2  │ staff1 │ 김직원 │ 일반 │ 잠김 │ 11-20 18:00│ [수정][잠금해제][비번초기화] │
└────┴────────┴────────┴──────┴──────┴────────────┴──────────────┘
⚠ 90일 이상 미접속 계정 1건 — 비활성화를 검토하세요.
```

## 2. 기능 목록

| ID | 기능 | 업무 규칙 |
|---|---|---|
| F-USER-01 | 사용자 목록/상세 | 비밀번호 해시는 어떤 응답에도 포함하지 않음 |
| F-USER-02 | 사용자 등록 | 아이디 4~20자 영문소문자/숫자, 중복 409. **임시 비밀번호는 서버가 생성해 1회만 응답**, `must_change_password=true` |
| F-USER-03 | 사용자 수정 | 이름, 역할, 상태(ACTIVE/DISABLED). **마지막 남은 ADMIN 은 USER 로 변경/비활성 불가(409)**, 본인 역할 변경 불가 |
| F-USER-04 | 잠금 해제 | `PATCH {"status":"ACTIVE"}` 로 처리, 실패횟수 0, 감사 로그 `UNLOCK` |
| F-USER-05 | 비밀번호 초기화 | 임시 비밀번호 생성 후 1회 응답, 대상의 모든 세션 종료, 감사 로그 `RESET_PW` |

## 3. API 상세

| 메서드 | URI | 요청 | 응답 |
|---|---|---|---|
| GET | `/api/v1/users?keyword=&role=&status=&inactiveDays=&page=&size=&sort=` | - | 200 페이지 (T02-01: `inactiveDays`=N일 이상 미접속(로그인 기록 없으면 등록일 기준), `sort` 허용: loginId·userName·lastLoginAt·createdAt, 기본 createdAt,desc) |
| GET | `/api/v1/users/{userId}` | - | 200 / 404 `USER_NOT_FOUND` |
| POST | `/api/v1/users` | `{loginId, userName, role}` | 201 + Location, `{userId, temporaryPassword}` / 409 `LOGIN_ID_DUPLICATED` |
| PATCH | `/api/v1/users/{userId}` | `{userName?, role?, status?}` | 200 / 409 `LAST_ADMIN_REQUIRED` |
| PUT | `/api/v1/users/{userId}/password` | - | 200 `{temporaryPassword}` |

## 4. 테스트 시나리오
| # | 시나리오 | 기대 |
|---|---|---|
| 1 | USER 권한으로 목록 조회 | 403 |
| 2 | 중복 아이디 등록 | 409 |
| 3 | 마지막 ADMIN 을 USER 로 변경 | 409 |
| 4 | 잠금 해제 후 로그인 | 성공 |
| 5 | 비밀번호 초기화 후 대상 기존 세션 | 401 |
| 6 | 응답 JSON 에 passwordHash 필드 없음 | 검증 |
