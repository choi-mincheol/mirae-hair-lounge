# 스택 함정 — 개발 환경 (embedded PostgreSQL · Gradle)

> 스택 공통 지식 (프로젝트 무관). 형식: [README.md](README.md)

### S-070 서버를 다시 띄우려는데 DB 포트가 사용 중
- **원인**: IDE Stop 연타·`kill -9` 로 embedded PostgreSQL 프로세스가 남음
- **해결**: 남은 PID 확인 후 정상 종료. 앱 종료는 Stop 한 번(SIGTERM)

### S-071 개발·테스트 DB 정렬 순서가 운영과 다르다
- **원인**: embedded DB 의 initdb 로케일은 실행 환경 값(예: `C.UTF-8`), 운영 설치는 다를 수 있음(예: `--locale=C`)
- **해결**: 한글 정렬이 중요한 화면은 로케일·콜레이션을 명시적으로 맞춘다

### S-072 embedded DB 를 IDE 실행에는 쓰고 운영 jar 에서는 빼고 싶다
- **해결**: Gradle `testAndDevelopmentOnly`(+ 컴파일용 `compileOnly`) 범위 + `@Profile("local")` + `@ConditionalOnClass` + 활성 플래그 — IDE·bootRun·테스트에는 포함, `bootJar` 에서는 자동 제외
