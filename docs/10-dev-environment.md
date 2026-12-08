# 10. 개발 환경 준비 · 두 PC 에서 이어서 작업하기

| 항목 | 내용 |
|---|---|
| 대상 | 맥북(현재 주 개발 PC, 준비 완료) · 집 윈도우 PC(아직 준비 전) — 같은 GitHub 저장소로 번갈아 작업 |
| 기준일 | 2026-12-08 (T00-10) |
| 관련 문서 | 운영 PC 설치는 [06-local-pc-operation.md](06-local-pc-operation.md), Redis 상세는 [09-redis-guide.md](09-redis-guide.md) |

> **윈도우에서 처음 개발을 시작할 때** Claude Code 에게 **"docs/10 의 윈도우 첫 점검 해줘"** 라고 하면 4장 순서대로 확인한다.
> Redis 설치 방식(WSL2 / Memurai)은 아직 정하지 않았다 — **그때 사용자에게 다시 확인한 뒤** 진행한다 (2026-12-08 사용자 지시).

---

## 1. 무엇이 공유되고, 무엇이 PC 마다 따로인가

| 항목 | 두 PC 사이 | 설명 |
|---|---|---|
| 코드·문서·규칙(`CLAUDE.md`, `.claude/`)·작업 기록(`docs/tasks/`)·로드맵 | **Git 으로 공유** | 커밋·푸시한 것만 넘어간다. 커밋하지 않은 변경은 넘어가지 않는다 |
| 비밀 값 `~/.mirae/mirae.env` | PC 마다 직접 작성 | 저장소·메신저·대화에 넣지 않는다. 두 PC 가 같은 값일 필요 없음 (개발 DB 가 PC 마다 따로라서) |
| 개발 DB 데이터 `~/.mirae/dev-pgdata` | PC 마다 따로 | 처음 실행하면 빈 DB 에 마이그레이션이 적용되고 초기 관리자가 새로 만들어진다. 화면 확인용 데이터는 그 PC 에서 다시 입력 |
| Redis | PC 마다 설치 | 맥: Homebrew / 윈도우: 2.3 |
| IntelliJ 설정(`.idea/`) | PC 마다 따로 | 저장소에서 제외됨 |
| Claude 대화 기록·메모리 | PC 마다 따로 | 작업 규칙은 `CLAUDE.md`·`.claude/` 에 있어 그대로 이어진다. 진행 상황은 `docs/07-roadmap.md` 와 마지막 `docs/tasks/{TaskID}.md` 가 인수인계 문서 |

`~` 는 사용자 폴더다 — 맥 `/Users/{사용자}`, 윈도우 `C:\Users\{사용자}` (앱은 `${user.home}` 으로 읽으므로 설정을 바꿀 필요 없음).

## 2. 준비물

| 준비물 | 맥북 (완료) | 윈도우 (할 일) |
|---|---|---|
| Git | 설치됨 | **Git for Windows** (Git Bash·OpenSSL 포함) — 2.1 |
| JDK | Amazon Corretto 25 | **Amazon Corretto 25** (Windows x64) — 2.2 |
| Redis (6.0 이상이면 충분) | Homebrew Redis 8.x, `brew services` 자동 실행 | **방식 미정 — 시작할 때 확인** (WSL2 추천 / Memurai) — 2.3 |
| 비밀 값 파일 | `~/.mirae/mirae.env` | `C:\Users\{사용자}\.mirae\mirae.env` — 2.4 |
| IntelliJ IDEA | 설치됨 | 설치 후 Gradle JVM 25 — 2.6 |
| Claude Code | 설치됨 | 윈도우용 설치 (명령은 Git Bash 로 실행된다) — 2.7 |
| PostgreSQL | 설치 불필요 (앱이 embedded PostgreSQL 18 을 띄움) | 설치 불필요 — 윈도우용 바이너리가 기본 포함 |

### 2.1 Git for Windows
- 설치 시 기본 옵션 그대로 (Git Bash 포함). 줄바꿈 변환 옵션은 무엇을 골라도 된다 — 저장소의 `.gitattributes` 가 텍스트 파일을 항상 **LF** 로 받게 한다 (윈도우 기본 CRLF 로 받으면 파일 내용을 읽는 가드 테스트가 깨질 수 있음)
- 이후 명령은 특별한 말이 없으면 **Git Bash** 에서 실행한다

### 2.2 JDK — Amazon Corretto 25
- Windows x64 MSI 설치 → 설치 화면에서 **JAVA_HOME 설정** 항목을 켠다
- 확인: `java -version` → `25` (Spring Boot·Java 버전은 사용자 지시 없이 바꾸지 않는다 — CLAUDE.md 규칙 4)

### 2.3 Redis — ⚠️ 방식 미정 (윈도우 개발 시작 시 사용자에게 확인)
윈도우에는 공식 Redis 가 없다. 테스트(15번 DB)와 앱(로그인 세션)에 꼭 필요하다. 이 앱은 기본 명령만 쓰므로 **Redis 6.0 이상**(또는 호환 제품)이면 된다.

| | A. WSL2 + Ubuntu (추천) | B. Memurai |
|---|---|---|
| 무엇 | 윈도우 기본 기능(WSL2)의 Ubuntu 에 **공식 Redis** 설치 | Redis 호환 윈도우용 제3자 제품 |
| 장점 | 맥과 같은 진짜 Redis, 무료 | 윈도우 서비스로 자동 실행, 설치 간단 |
| 단점 | WSL 은 윈도우 로그인 후 처음 실행할 때 켜진다 → 개발 전 Ubuntu 창을 한 번 열기(또는 작업 스케줄러 등록) | 제3자 제품 — 무료 판의 사용 조건을 설치 때 직접 확인 |

**A. WSL2 + Ubuntu**
```powershell
# PowerShell (관리자) — 설치 후 재부팅, Ubuntu 첫 실행 때 리눅스 사용자 이름·비밀번호를 만든다
wsl --install -d Ubuntu
```
```bash
# Ubuntu 창에서
sudo apt update && sudo apt install -y redis-server
sudo nano /etc/redis/redis.conf
#   bind 127.0.0.1 -::1          ← 루프백만 (외부 접속 차단)
#   requirepass <강력한 비밀번호>  ← mirae.env 의 MIRAE_REDIS_PASSWORD 와 같게
# 자동 실행: /etc/wsl.conf 에 아래 두 줄 → PowerShell 에서 wsl --shutdown → Ubuntu 다시 열기
#   [boot]
#   systemd=true
sudo systemctl enable --now redis-server
redis-cli --askpass ping          # 비밀번호 입력 → PONG
```
- 윈도우 쪽 연결 확인 (PowerShell): `Test-NetConnection 127.0.0.1 -Port 6379` → `TcpTestSucceeded : True` (WSL2 는 윈도우의 127.0.0.1 을 Ubuntu 로 전달한다)

**B. Memurai**
- memurai.com 에서 설치 → 윈도우 서비스로 등록·자동 실행
- 설치 폴더의 설정 파일(`memurai.conf`)에 `bind 127.0.0.1`, `requirepass <강력한 비밀번호>` → 서비스 재시작
- 확인: `memurai-cli` 실행 → `AUTH <비밀번호>` → `PING` → `PONG` (비밀번호를 명령줄 인자로 넣지 않는다 — 명령 기록에 남음)

> 정한 방식은 이 문서 5장 "윈도우 확인 기록" 과 [09-redis-guide.md](09-redis-guide.md) 7장에 적는다.

### 2.4 비밀 값 파일 — `~/.mirae/mirae.env`
```bash
# Git Bash — 첫 줄을 주석으로 둔다 (메모장이 BOM 을 붙여도 첫 키가 깨지지 않게)
mkdir -p ~/.mirae
cat > ~/.mirae/mirae.env <<'EOF'
# 미래미용마트 ERP 비밀 값 (이 PC 전용, 저장소·메신저에 올리지 않는다)
MIRAE_REDIS_PASSWORD=여기에_Redis_비밀번호
MIRAE_JWT_SECRET=여기에_openssl_rand_-base64_48_결과
# 초기 관리자 — 관리자가 없을 때만 1회 사용. 콘솔에 "초기 관리자 계정을 만들었습니다" 가 나오면 비밀번호 줄을 지운다
MIRAE_INIT_ADMIN_LOGIN_ID=admin
MIRAE_INIT_ADMIN_PASSWORD=여기에_임시_비밀번호
MIRAE_INIT_ADMIN_NAME=최대표
# 공급자(우리 회사) 정보 — 거래명세서 "공급자" 칸 (T06-05). 비어 있으면 "(설정 필요)" 로 인쇄. 바꾼 뒤 프로그램을 다시 시작
MIRAE_COMPANY_NAME=미래미용마트
MIRAE_COMPANY_BUSINESS_NO=여기에_사업자등록번호
MIRAE_COMPANY_OWNER_NAME=최대표
MIRAE_COMPANY_ADDRESS=여기에_사업장_주소
MIRAE_COMPANY_TEL=여기에_전화번호
EOF
openssl rand -base64 48      # JWT 시크릿 생성 (Git Bash 에 포함) → 위 파일에 붙여 넣는다
```
- 편집은 IntelliJ·메모장 모두 가능, **UTF-8** 로 저장 (한글 이름 때문). 값에 역슬래시(`\`)는 쓰지 않는다
- 권한: 윈도우 사용자 폴더는 본인 계정만 접근하므로 `chmod` 는 필요 없다 (PC 를 다른 계정과 같이 쓰면 `.mirae` 폴더 속성 → 보안에서 본인만 남긴다)
- 규칙·형식 상세: [06-local-pc-operation.md](06-local-pc-operation.md) 2.3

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
- 실행: `MiraeApplication` ▶ — 프로파일을 따로 지정하지 않아도 **local** 이 기본 (`application.yml`)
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
2. Redis 가 켜져 있는지 확인 (맥: `brew services list` / 윈도우: 2.3 에서 정한 방식)
3. Claude 에게 **"git pull 받았어. 로드맵과 마지막 작업 기록 보고 이어서 진행해줘"**
4. 개발 DB 데이터는 PC 마다 다르다 — 새 마이그레이션은 앱 실행 때 자동 적용되고, 화면 확인용 데이터는 그 PC 에서 입력

**주의**
- 같은 브랜치를 두 PC 에서 동시에 고치지 않는다 (충돌). 옮기기 전에 반드시 푸시, 옮긴 뒤 반드시 pull
- 비밀 값·개발 DB 는 Git 으로 옮기지 않는다

## 4. 윈도우 첫 점검 (Claude 에게 "docs/10 의 윈도우 첫 점검 해줘")

| # | 확인 | 기대 결과 |
|---|---|---|
| 1 | `java -version`, `git --version` | Java 25, Git for Windows |
| 2 | `git config user.name` / `user.email` (저장소 로컬) | 개인 계정 |
| 3 | `git ls-files --eol \| grep -c "w/crlf"` | 0 |
| 4 | **Redis 방식을 사용자에게 확인** (2.3 A/B) → 설치·실행 | `PONG`, 6379 연결 성공 |
| 5 | `~/.mirae/mirae.env` 의 키 이름만 확인 (**값은 출력하지 않는다**) | `MIRAE_REDIS_PASSWORD`, `MIRAE_JWT_SECRET` 있음 |
| 6 | `./gradlew clean build` (첫 빌드는 Gradle·의존성 내려받기로 오래 걸림, 빌드 중 절전 안 되게) | BUILD SUCCESSFUL, 테스트 전부 통과 |
| 7 | Redis 15번 DB 남은 키 (CLAUDE.md 11장 윈도우 명령) | 0개 |
| 8 | 사용자가 IntelliJ 에서 `MiraeApplication` 실행 → 로그인 | `Started MiraeApplication`, 초기 관리자 생성 로그, 대시보드 화면 |
| 9 | 결과를 5장에 기록하고, 생긴 문제는 6장·`.claude/project/troubleshooting/` 에 추가 → 커밋 | |

## 5. 윈도우 확인 기록

| 날짜 | Redis 방식 | Java | 빌드 결과 | 비고 |
|---|---|---|---|---|
| (첫 점검 후 기록) | | | | |

## 6. 윈도우에서 생길 수 있는 문제

| 증상 | 원인 · 대처 |
|---|---|
| 테스트가 Redis 연결 실패로 대거 실패 / 앱 기동 시 "Redis 에 연결할 수 없습니다" | Redis 가 꺼져 있음 (WSL 은 윈도우 로그인 후 Ubuntu 를 열어야 켜질 수 있음) 또는 비밀번호 불일치 → 2.3 |
| 빌드가 수십 분 걸리거나 멈춘 듯함 | 빌드 중 절전·화면 꺼짐 → 전원 설정에서 "절전 안 함" (맥의 `caffeinate` 에 해당) |
| "이전에 실행한 개발 DB(PostgreSQL, PID …)가 아직 실행 중" | Stop 연타 등으로 DB 가 남음 → 다른 서버가 없으면 `taskkill /PID {번호} /F` |
| 포트 8080·15432 사용 중 | `netstat -ano \| findstr :8080` 으로 PID 확인 → `taskkill /PID {번호} /F` |
| 하네스·테이블 문서·템플릿 검사 테스트가 이상하게 실패, diff 전체가 바뀜 | 파일이 CRLF 로 바뀜 → `.gitattributes` 확인 후 `git add --renormalize .` |
| 방화벽이 java·postgres 허용을 묻는다 | 앱·DB·Redis 는 127.0.0.1 만 쓰므로 허용하지 않아도(취소) 동작한다 |
