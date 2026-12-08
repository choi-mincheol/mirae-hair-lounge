# 01. 불변 규칙 — 바꾸면 보안·운영 사고

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-08, T08-01 완료 시점)
> **언제 읽나**: **항상 (CLAUDE.md 가 자동으로 읽음)**. 특히 인증·보안·트랜잭션 코드를 고치기 전
> **언제 고치나**: 깨면 안 되는 규칙이 새로 생기거나, 승인을 받아 규칙을 바꿀 때 — 코드와 같은 커밋에서. 목차: [README.md](README.md) · 갱신 규칙: [../harness/maintenance.md](../harness/maintenance.md)

> 아래 규칙을 바꿔야 하면 **멈추고 사용자 승인**을 받는다 (CLAUDE.md 규칙 10 — 보안 설정 변경). "단순화"·"리팩터링" 명목으로도 바꾸지 않는다.

| 규칙 | 이유 / 근거 |
|---|---|
| 인증 쿠키 `MIRAE_AT`/`MIRAE_RT` 는 HttpOnly·SameSite=Strict·세션 쿠키 | 토큰 탈취 방지 (W-4), `AuthCookieWriter` |
| Refresh Token 회전·재사용 판정은 Redis Lua 로 원자 처리, 유예 10초 | 동시 재발급 경쟁 (T01-05), `RedisSessionStore` |
| **CSRF 토큰은 요청마다 교체하지 않는다** (`NullAuthenticatedSessionStrategy`), 로그인 성공 시에만 폐기 | 요청마다 교체하면 화면 토큰이 낡아 모든 변경 요청 403 → S-022 |
| 로그인 응답의 쿠키는 서블릿 응답에 직접 추가 | `ResponseEntity` 의 `Set-Cookie` 가 다른 쿠키 헤더를 덮어씀 → S-023 |
| 위조 Access Token 은 재발급하지 않음 (만료·없음만) | JWT 시크릿 교체 시 전원 로그아웃 정책 |
| 역할·상태 변경, 비밀번호 초기화 → 대상 세션 전부 종료 | 토큰에 역할이 있어 즉시 반영 필요 (T02-02) |
| 비밀번호 변경 필요 사용자는 허용 목록 외 전부 차단 (기본 차단) | ISMS A-6, `PasswordChangeRequiredFilter` |
| 로그인 실패·잠금 기록은 롤백되지 않게 (`noRollbackFor`, 접속기록 `REQUIRES_NEW`) | 실패 기록 유실 방지 → S-030 |
| 계정 존재 여부를 문구·응답 시간으로 노출하지 않음 | ISMS A-5, `LoginService` 가짜 해시 비교 |
| 로그·응답에 비밀번호·토큰·해시 원문 없음, 민감 record 는 `toString` 재정의 | ISMS L-4 |
| 접속기록 테이블은 앱 계정이 수정·삭제 불가 | ISMS L-3 |
| 감사 로그(`audit_log`)는 앱 계정이 수정·삭제 불가, 변경 기록은 업무와 같은 트랜잭션(MANDATORY)·원문 조회 기록은 별도 트랜잭션 + 기록 실패 시 원문 미제공, 상세에 비밀번호·해시·토큰 없음(`AuditChanges` 차단) | ISMS L-2·L-3, T08-01 (`AuditSchemaTest`, `AuditLoggerTest`) |
| 정렬 컬럼 `${}` 금지 (enum + `<choose>`) | SQL Injection |
| 비밀 값은 저장소 밖 (`~/.mirae/mirae.env`), 커밋 전 비밀값 점검 | CLAUDE.md 규칙 11 |

---
