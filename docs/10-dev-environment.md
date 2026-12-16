# 10. 개발 환경 준비 · 두 PC 에서 이어서 작업하기

| 항목 | 내용 |
|---|---|
| 대상 | 맥북(현재 주 개발 PC, 준비 완료) · 집 윈도우 PC(아직 준비 전) — 같은 GitHub 저장소로 번갈아 작업 |
| 기준일 | 2026-12-16 (T11-03 — Redis·필수 비밀 값 파일 없음, 실행 구성 공유) · 최초 2026-12-08 (T00-10) |
| 관련 문서 | 운영 PC 설치는 [06-local-pc-operation.md](06-local-pc-operation.md) |

> **요약 — 어느 PC 든 준비물은 Git · JDK 25 · IntelliJ 뿐이다.** 저장소를 받아 IntelliJ 로 열고 실행 구성 **`MiraeApplication (local)`** ▶ 를 누르면 된다.
> PostgreSQL·Redis 설치도, 비밀 값 파일도 필요 없다 (T11-01·02 에서 JWT·Redis 삭제, 2026-12-16).
> 윈도우에서 처음 시작할 때 Claude Code 에게 **"docs/10 의 윈도우 첫 점검 해줘"** 라고 하면 4장 순서대로 확인한다.

---

## 1. 무엇이 공유되고, 무엇이 PC 마다 따로인가

| 항목 | 두 PC 사이 | 설명 |
|---|---|---|
| 코드·문서·규칙(`CLAUDE.md`, `.claude/`)·작업 기록(`docs/tasks/`)·로드맵 | **Git 으로 공유** | 커밋·푸시한 것만 넘어간다. 커밋하지 않은 변경은 넘어가지 않는다 |
| IntelliJ 실행 구성 `.run/MiraeApplication.run.xml` | **Git 으로 공유** (T11-03) | 받으면 IntelliJ 실행 목록에 `MiraeApplication (local)` 이 바로 생긴다. 환경변수·비밀 값이 들어 있지 않다 (`RunConfigurationTest` 가 검사) |
| 개인 설정 파일 `~/.mirae/mirae.env` | PC 마다 따로 — **선택** | 없어도 앱 기동·빌드가 된다. 최초 관리자 아이디·비밀번호를 미리 정해 두고 싶을 때만 만든다 (2.4). 저장소·메신저·대화에 넣지 않는다 |
| 개발 DB 데이터 `~/.mirae/dev-pgdata` | PC 마다 따로 | 처음 실행하면 빈 DB 에 마이그레이션이 적용된다. 화면 확인용 데이터는 그 PC 에서 다시 입력 |
| IntelliJ 그 밖의 설정(`.idea/`) | PC 마다 따로 | 저장소에서 제외됨 |
| Claude 대화 기록·메모리 | PC 마다 따로 | 작업 규칙은 `CLAUDE.md`·`.claude/` 에 있어 그대로 이어진다. 진행 상황은 `docs/07-roadmap.md` 와 마지막 `docs/tasks/{TaskID}.md` 가 인수인계 문서 |

`~` 는 사용자 폴더다 — 맥 `/Users/{사용자}`, 윈도우 `C:\Users\{사용자}` (앱은 `${user.home}` 으로 읽으므로 설정을 바꿀 필요 없음).

## 2. 준비물

| 준비물 | 맥북 (완료) | 윈도우 (할 일) |
|---|---|---|
| Git | 설치됨 | **Git for Windows** (Git Bash 포함) — 2.1 |
| JDK | Amazon Corretto 25 | **Amazon Corretto 25** (Windows x64) — 2.2 |
| IntelliJ IDEA | 설치됨 | 설치 후 Gradle JVM 25 — 2.6 |
| Claude Code | 설치됨 | 윈도우용 설치 (명령은 Git Bash 로 실행된다) — 2.7 |
| PostgreSQL | 설치 불필요 (앱이 embedded PostgreSQL 18 을 띄움) | 설치 불필요 — 윈도우용 바이너리가 기본 포함 |
| Redis | **필요 없음** (T11-02 에서 삭제 — 이미 설치했다면 `brew services stop redis` 로 꺼도 됨) | 필요 없음 |
| 개인 설정 파일 | 선택 — 2.4 | 선택 — 2.4 |

### 2.1 Git for Windows
- 설치 시 기본 옵션 그대로 (Git Bash 포함). 줄바꿈 변환 옵션은 무엇을 골라도 된다 — 저장소의 `.gitattributes` 가 텍스트 파일을 항상 **LF** 로 받게 한다 (윈도우 기본 CRLF 로 받으면 파일 내용을 읽는 가드 테스트가 깨질 수 있음)
- 이후 명령은 특별한 말이 없으면 **Git Bash** 에서 실행한다

### 2.2 JDK — Amazon Corretto 25
- Windows x64 MSI 설치 → 설치 화면에서 **JAVA_HOME 설정** 항목을 켠다
- 확인: `java -version` → `25` (Spring Boot·Java 버전은 사용자 지시 없이 바꾸지 않는다 — CLAUDE.md 규칙 4)

### 2.3 (삭제) Redis
- T11-02(2026-12-16)에서 Redis 를 없앴다. 로그인 세션은 개발 DB(PostgreSQL)의 `spring_session` 에 저장된다. 이전 설치 안내(WSL2·Memurai)는 Git 이력에 있다

### 2.4 개인 설정 파일 — `~/.mirae/mirae.env` (선택)
없으면 만들지 않아도 된다. 만들 때만 아래처럼:
```bash
# Git Bash / 맥 터미널 — 첫 줄을 주석으로 둔다 (메모장이 BOM 을 붙여도 첫 키가 깨지지 않게)
mkdir -p ~/.mirae
cat > ~/.mirae/mirae.env <<'EOF'
# 미래미용마트 ERP 개인 설정 (이 PC 전용, 저장소·메신저에 올리지 않는다)
# 초기 관리자 — 관리자가 없을 때만 1회 사용. 콘솔에 "초기 관리자 계정을 만들었습니다" 가 나오면 비밀번호 줄을 지운다
MIRAE_INIT_ADMIN_LOGIN_ID=admin
MIRAE_INIT_ADMIN_PASSWORD=여기에_임시_비밀번호
MIRAE_INIT_ADMIN_NAME=최대표
EOF
```
- 파일이 없으면 처음 실행할 때 관리자가 없으므로 초기 관리자를 만들지 않는다 → 관리자 계정이 필요하면 이 파일을 만든 뒤 다시 실행한다 (규칙: [06-local-pc-operation.md](06-local-pc-operation.md) 2.3)
- 예전에 넣었던 `MIRAE_REDIS_PASSWORD`·`MIRAE_JWT_SECRET` 은 이제 읽지 않는다 — 지워도 된다
- 편집은 IntelliJ·메모장 모두 가능, **UTF-8** 로 저장 (한글 이름 때문). 값에 역슬래시(`\`)는 쓰지 않는다
- 권한: 맥은 `chmod 600 ~/.mirae/mirae.env`. 윈도우 사용자 폴더는 본인 계정만 접근하므로 그대로 둔다

### 2.5 저장소 내려받기 · Git 사용자
```bash
# 영문·공백 없는 폴더 권장 (예: C:\dev)
mkdir -p /c/dev && cd /c/dev
git clone https://github.com/choi-mincheol/mirae-hair-lounge.git
cd mirae-hair-lounge
# 커밋 작성자는 이 저장소에만 개인 계정으로 (회사 계정 금지 — CLAUDE.md 6장)
git config user.name "choi-mincheol"
git config user.email "<개인 GitHub 계정 이메일>"
git ls-files --eol | grep -c "w/crlf"     # 0 이어야 한다 (줄바꿈 LF 확인)
```
- 첫 푸시 때 Git Credential Manager 가 GitHub 로그인 창을 띄운다

### 2.6 IntelliJ IDEA
- Open → 저장소 폴더 (Gradle 프로젝트로 열기)
- Settings → Build Tools → Gradle → **Gradle JVM: Corretto 25** / Project Structure → SDK: Corretto 25
- 실행: 위쪽 실행 목록에서 **`MiraeApplication (local)`** ▶ (저장소의 `.run/` 에서 자동으로 불러온 공유 실행 구성 — Community·Ultimate 모두 동작). 프로파일은 지정하지 않아도 **local** 이 기본 (`application.yml`)
  - 이전에 직접 만든 `MiraeApplication` 실행 구성이 있어도 그대로 써도 된다 (같은 클래스). 환경변수는 넣지 않는다
  - 콘솔에 `Started MiraeApplication` → 브라우저 `http://127.0.0.1:8080`
- 종료: **Stop 한 번** (연타 금지 — 개발 DB 프로세스가 남음)
- 콘솔 한글이 깨지면 Settings → Editor → General → Console → Default Encoding: UTF-8

### 2.7 Claude Code (윈도우)
- 윈도우용으로 설치하고 저장소 폴더에서 실행한다. 명령은 Git Bash 로 실행되므로 `./gradlew clean build` 등 문서의 명령이 그대로 동작한다
- `CLAUDE.md` 가 자동으로 읽혀 같은 규칙·절차로 작업한다. 맥북 Claude 의 메모리는 넘어오지 않는다 (필요한 규칙은 `CLAUDE.md` 에 있다)

## 3. 두 PC 를 오가며 작업하기 (매번)

**자리를 옮기기 전 (지금 PC)**
1. Claude 에게 **"지금까지 커밋하고 푸시해줘"** — 푸시는 사용자가 지시할 때만 한다 (CLAUDE.md 규칙 3). task 중간이면 작업 중인 `feature/…` 브랜치를 푸시한다
2. IntelliJ 에서 서버를 **Stop 한 번**으로 끈다 (연타 금지 — 개발 DB 프로세스가 남음)

**옮긴 뒤 (다른 PC)**
1. `git fetch` → `git pull` (작업 중이던 브랜치면 `git checkout feature/…` 후 `git pull`)
2. Claude 에게 **"git pull 받았어. 로드맵과 마지막 작업 기록 보고 이어서 진행해줘"**
3. 개발 DB 데이터는 PC 마다 다르다 — 새 마이그레이션은 앱 실행 때 자동 적용되고, 화면 확인용 데이터는 그 PC 에서 입력

**주의**
- 같은 브랜치를 두 PC 에서 동시에 고치지 않는다 (충돌). 옮기기 전에 반드시 푸시, 옮긴 뒤 반드시 pull
- 개인 설정 파일·개발 DB 는 Git 으로 옮기지 않는다

## 4. 윈도우 첫 점검 (Claude 에게 "docs/10 의 윈도우 첫 점검 해줘")

| # | 확인 | 기대 결과 |
|---|---|---|
| 1 | `java -version`, `git --version` | Java 25, Git for Windows |
| 2 | `git config user.name` / `user.email` (저장소 로컬) | 개인 계정 |
| 3 | `git ls-files --eol \| grep -c "w/crlf"` | 0 |
| 4 | `~/.mirae/mirae.env` 가 있으면 키 이름만 확인 (**값은 출력하지 않는다**) — 없어도 된다 | (선택) 초기 관리자 키 |
| 5 | `./gradlew clean build` (첫 빌드는 Gradle·의존성 내려받기로 오래 걸림, 빌드 중 절전 안 되게) | BUILD SUCCESSFUL, 테스트 전부 통과 |
| 6 | 사용자가 IntelliJ 에서 `MiraeApplication (local)` 실행 → 로그인 | `Started MiraeApplication`, (mirae.env 가 있으면) 초기 관리자 생성 로그, 대시보드 화면 |
| 7 | 결과를 5장에 기록하고, 생긴 문제는 6장·`.claude/project/troubleshooting/` 에 추가 → 커밋 | |

## 5. 윈도우 확인 기록

| 날짜 | Java | 빌드 결과 | 실행 결과 | 비고 |
|---|---|---|---|---|
| (첫 점검 후 기록) | | | | |

## 6. 윈도우에서 생길 수 있는 문제

| 증상 | 원인 · 대처 |
|---|---|
| 앱 기동 시 Flyway 오류 `Migration V9__create_session_store.sql failed` … `check constraint "ck_login_history_event_type" … is violated by some row` | **T11-01 이전에 쓰던 개발 DB** 에 토큰 재사용(`TOKEN_REUSE`) 접속기록이 남아 있음 → 아래 "개발 DB 초기화" (맥·윈도우 공통, 개발 데이터만 지워짐) |
| 앱 기동 시 `Could not resolve placeholder 'MIRAE_REDIS_PASSWORD'` / `MIRAE_JWT_SECRET` | 옛 코드(T11 이전)를 실행 중 → `git pull` 로 최신 코드를 받는다 |
| 빌드가 수십 분 걸리거나 멈춘 듯함 | 빌드 중 절전·화면 꺼짐 → 전원 설정에서 "절전 안 함" (맥의 `caffeinate` 에 해당) |
| "이전에 실행한 개발 DB(PostgreSQL, PID …)가 아직 실행 중" | Stop 연타 등으로 DB 가 남음 → 다른 서버가 없으면 `taskkill /PID {번호} /F` |
| 포트 8080·15432 사용 중 | `netstat -ano \| findstr :8080` 으로 PID 확인 → `taskkill /PID {번호} /F` |
| 하네스·테이블 문서·템플릿 검사 테스트가 이상하게 실패, diff 전체가 바뀜 | 파일이 CRLF 로 바뀜 → `.gitattributes` 확인 후 `git add --renormalize .` |
| 방화벽이 java·postgres 허용을 묻는다 | 앱·DB 는 127.0.0.1 만 쓰므로 허용하지 않아도(취소) 동작한다 |

### 개발 DB 초기화 (맥·윈도우 공통)
개발 DB 는 화면 확인용이라 지워도 된다 (운영 DB 와 무관). **서버를 끈 상태에서** 데이터 폴더를 지우면 다음 실행 때 빈 DB 로 새로 만들고 마이그레이션(V1~)을 처음부터 적용한다.
```bash
# IntelliJ 에서 서버를 Stop 한 뒤 — Git Bash / 맥 터미널
rm -rf ~/.mirae/dev-pgdata
```
- 다시 실행하면 관리자가 없으므로 `~/.mirae/mirae.env` 의 초기 관리자 설정(2.4)으로 관리자가 새로 만들어진다
- 서버가 켜진 채 지우면 DB 프로세스가 꼬인다 — 반드시 Stop 후
