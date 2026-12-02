# 문제 해결 — 개발 환경 · 운영

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-070 서버를 다시 띄우려는데 DB 포트가 사용 중
- **원인**: IntelliJ Stop 연타·`kill -9` 로 embedded PostgreSQL 프로세스가 남음
- **해결**: 기동 로그가 안내하는 PID 확인 후 종료. 앞으로는 Stop 한 번만
- **출처**: T00-04

### TS-071 AI 가 서버를 직접 띄워 확인하려 함
- **규칙**: AI 는 `bootRun` 등으로 서버를 띄우지 않는다 (CLAUDE.md 규칙 5). 검증은 자동 테스트(필요하면 RANDOM_PORT 실제 서버 테스트), 사람 확인은 IntelliJ `MiraeApplication` 실행 안내

### TS-072 커밋에 비밀 값이 섞일 위험
- **해결**: 커밋 전 `git diff --cached` 에서 `~/.mirae/mirae.env` 의 JWT 시크릿·Redis 비밀번호·개발 비밀번호가 0건인지 확인 (SKILL.md 7단계)

### TS-073 개발·테스트 DB 정렬 로케일이 운영과 다를 수 있다
- **현황**: embedded DB 는 실행 환경 로케일(`C.UTF-8`), 운영 Homebrew 는 `--locale=C`. 한글 정렬이 중요한 화면에서 로케일 명시 검토
- **출처**: T00-04
