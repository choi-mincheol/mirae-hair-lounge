# 레시피 — 설정값 추가 · 새 의존성

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-02, T02-03 완료 시점)
> **언제 읽나**: `application*.yml` 설정이나 의존성을 추가할 때
> **언제 고치나**: 설정·의존성 규칙이 바뀔 때 — 코드와 같은 커밋에서. 목차: [../README.md](../README.md) · 갱신 규칙: [../../harness/maintenance.md](../../harness/maintenance.md)

## 1. 설정값 추가
- 정책값은 `application.yml` 의 `mirae.*` + `@ConfigurationProperties` record (생성자에서 검증 → 잘못된 값이면 기동 실패). 등록은 `AuthConfig` 처럼 `@EnableConfigurationProperties`
- 비밀 값은 `${ENV_NAME}` 참조만, 실제 값은 `~/.mirae/mirae.env`. 설정 키가 실제로 적용되는지 테스트로 고정 (Spring Boot 4 는 잘못된 키를 조용히 무시 → S-001)

## 2. 새 의존성 (승인 필요)
- Boot 관리 버전 우선, Jackson 3(`tools.jackson`) 호환 확인 → S-004. `CLAUDE.md` 6장 "승인된 추가 의존성" 에 기록

---
