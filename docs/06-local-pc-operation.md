# 06. 개인 PC 설치 · 운영 가이드

> 개발은 일반 스프링 프로젝트처럼 localhost에서 진행하고, 운영은 **개인 PC 1대**에 설치해서 쓴다.
> 이 문서는 단계별로 채워지며, 실제 스크립트는 T08-03 에서 승인 후 작성한다.

## 0. 현재 PC 점검 결과 (2026-11-27)

| 항목 | 상태 | 조치 |
|---|---|---|
| JDK | ✅ Amazon Corretto 25.0.5 설치됨 | - |
| Gradle | ❌ 미설치 | **설치 불필요** — 프로젝트에 Gradle Wrapper(`./gradlew`) 포함 예정 |
| PostgreSQL | ❌ 미설치 | **개발 단계에서는 설치 불필요** (2026-12-01 결정) — IntelliJ `MiraeApplication` 실행 / `./gradlew bootRun` 시 앱이 개발용 embedded PostgreSQL 18 을 함께 띄움. 운영 PC 설치는 T08-03 (아래 2.1 참고) |
| Redis | ✅ 8.12.0 설치 (2026-12-01) | `brew services` 자동 실행, 루프백 바인딩, `requirepass` 설정 완료 (아래 2.2, `09-redis-guide.md`) |
| Docker | ❌ 미설치 | 사용하지 않는 구성으로 설계 (테스트는 embedded-postgres 권장) |
| Homebrew | ✅ 5.1.5 | 설치 도구로 사용 |
| Git | ✅ 2.53.0 | ⚠️ 전역 user.email 이 회사 메일로 설정됨 → 저장소 로컬 설정 권장(3장) |

---

## 1. 운영 구성도

```
[운영 PC]
 ├─ mirae-erp.jar  (Spring Boot, 127.0.0.1:8080)  ← 로그인 시 자동 실행(launchd)
 ├─ PostgreSQL 18  (127.0.0.1:5432, DB: mirae, 계정: mirae_owner / mirae_app)
 ├─ Redis 8        (127.0.0.1:6379, requirepass)
 ├─ ~/.mirae/
 │   ├─ mirae.env           ← 비밀 값 (권한 600, 저장소 밖)
 │   ├─ logs/               ← 앱 로그 (롤링 30일)
 │   └─ backup/             ← DB 백업 (암호화, 30일 보관)
 └─ 외부 백업 위치 (USB 외장디스크 또는 개인 클라우드 폴더)
```

---

## 2. 개발 환경 준비 (macOS, 지금 단계에서 필요)

> **윈도우 개발 PC** 준비와 맥북 ↔ 윈도우 인수인계는 [10-dev-environment.md](10-dev-environment.md) 를 따른다 (T00-10). 이 장은 맥북 기준이다.

> 아래 명령은 사용자가 직접 실행합니다. (Claude Code에서는 `! 명령어` 로 실행 가능)

### 2.1 PostgreSQL — 개발 단계에서는 설치하지 않음 (운영 PC 설치 시 참고, T08-03)

> **개발**: 설치 없이 IntelliJ 에서 `MiraeApplication` 을 평소처럼 실행하거나 `./gradlew bootRun` 으로 실행한다. (T00-04)
> - local 프로파일이면 앱(`global/config/devdb/LocalDevDatabaseConfig`)이 개발용 embedded PostgreSQL 18 을 `127.0.0.1:15432` 에 먼저 띄운다
> - IntelliJ 가 의존성을 못 찾으면 Gradle 창에서 **Reload All Gradle Projects** 후 다시 실행
> - 데이터: `~/.mirae/dev-pgdata` (재시작해도 유지). 초기화하려면 서버 종료 후 `rm -rf ~/.mirae/dev-pgdata`
> - 종료: IntelliJ Stop(한 번), Ctrl+C, SIGTERM → DB 도 함께 종료. 강제 종료(`kill -9`)로 DB 가 남으면 다음 기동 시 PID 와 함께 안내 메시지가 나온다
> - 개발용 DB 는 trust 인증(비밀번호 미검사)이므로 **실제 고객 데이터를 넣지 않는다**
> - DB 내용 확인: `psql` 이 없으므로 IntelliJ Database 도구 등으로 `127.0.0.1:15432 / mirae / mirae_app`(비밀번호 없음) 접속
>
> **운영 PC 설치 시 주의 (T08-03 에서 스크립트화)**
> - Homebrew 는 superuser 를 `postgres` 가 아닌 **macOS 사용자명**으로 만든다.
> - Homebrew 기본 `pg_hba.conf` 는 로컬 접속을 **`trust`(비밀번호 없이 허용)** 로 둔다 → 모든 계정 비밀번호를 설정한 **뒤** `scram-sha-256` 으로 바꿔야 한다. (순서가 바뀌면 접속 불가)

```bash
brew install postgresql@18
brew services start postgresql@18
# PATH 등록 (zsh)
echo 'export PATH="/opt/homebrew/opt/postgresql@18/bin:$PATH"' >> ~/.zshrc && source ~/.zshrc

# DB / 앱 계정 생성 — 비밀번호는 프롬프트로 입력 (명령 기록에 남지 않도록)
# 계정 분리 (ISMS): 스키마 소유·마이그레이션용 / 앱 런타임용
createuser --pwprompt mirae_owner
createuser --pwprompt mirae_app
createdb --owner=mirae_owner mirae
# mirae_app 의 테이블 권한은 Flyway V1 마이그레이션이 부여 (docs/08-table-spec.md 0.5)

# superuser 비밀번호 설정 후, 로컬 접속 인증을 trust → scram-sha-256 으로 변경
psql -d postgres -c '\password'
cd /opt/homebrew/var/postgresql@18 && sed -i.bak 's/trust$/scram-sha-256/' pg_hba.conf
brew services restart postgresql@18
```

### 2.2 Redis (개발 PC 설치 완료 2026-12-01 — 상세 설명은 `09-redis-guide.md`)
```bash
brew install redis
# 비밀번호 설정: /opt/homebrew/etc/redis.conf 에서
#   bind 127.0.0.1 -::1
#   requirepass <강력한 비밀번호>
brew services start redis
```

### 2.3 비밀 값 파일 (저장소 밖)
```bash
mkdir -p ~/.mirae && chmod 700 ~/.mirae
cat > ~/.mirae/mirae.env <<'EOF'
MIRAE_DB_URL=jdbc:postgresql://127.0.0.1:5432/mirae
MIRAE_DB_USERNAME=mirae_app
MIRAE_FLYWAY_USERNAME=mirae_owner
MIRAE_FLYWAY_PASSWORD=여기에_owner_비밀번호
MIRAE_DB_PASSWORD=여기에_DB_비밀번호
MIRAE_REDIS_PASSWORD=여기에_Redis_비밀번호
MIRAE_JWT_SECRET=여기에_openssl_rand_-base64_48_결과
# 초기 관리자 (관리자가 없을 때만 1회 사용 — 계정이 만들어지면 아래 두 줄을 지운다, T01-07)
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
chmod 600 ~/.mirae/mirae.env
# JWT 시크릿 생성: openssl rand -base64 48
```
- **회사 정보(`MIRAE_COMPANY_*`, T06-05)**: 비밀 값은 아니지만 회사 고유 정보라 저장소 대신 이 파일에 둔다. 사업자번호·전화는 하이픈 없이 적어도 인쇄 때 형식을 맞춘다. 운영 실행 스크립트(T08-03)가 이 파일을 환경변수로 읽을 때 **공백이 있는 값(주소)** 이 깨지지 않는지 그때 확인한다
- **개발(local)**: 앱이 이 파일을 직접 읽는다(`spring.config.import`, T00-05). IntelliJ 실행 구성·터미널에 환경변수를 넣을 필요가 없다.
  - 현재 개발 PC 에는 `MIRAE_REDIS_PASSWORD`, `MIRAE_JWT_SECRET`(T01-02, 384bit) 가 들어 있다. (임시 개발 로그인 `MIRAE_DEV_LOGIN_PASSWORD` 는 T01-04 에서 제거 — 로그인은 DB 계정으로만) DB 는 embedded 개발 DB 라 비밀번호 불필요
  - `MIRAE_JWT_SECRET` 이 없거나 Base64 256bit 미만이면 **앱이 기동되지 않는다** (원인·생성 방법이 오류 메시지에 나옴). 시크릿이 노출되면 새로 만들어 교체한다 → 기존 로그인 토큰은 모두 무효가 된다
  - properties 형식으로 읽으므로 값에 역슬래시(`\`)를 쓰지 않는다 (`openssl rand -hex 32` 권장)
  - 파일은 **UTF-8** 로 저장한다. 앱은 `[encoding=utf-8]` 로 읽으므로 한글 값(관리자 이름 등)도 그대로 들어간다 (T01-07 보완 — 이전에는 한글이 깨졌음)
- **초기 관리자 (T01-07)**: 관리자가 한 명도 없을 때 `MIRAE_INIT_ADMIN_LOGIN_ID`·`MIRAE_INIT_ADMIN_PASSWORD` 로 기동 시 1회 생성된다.
  - 아이디: 영문 소문자·숫자 4~20자 / 비밀번호: 영문·숫자·특수문자 3종 8자 이상 또는 2종 10자 이상, 아이디 포함 금지, 같은 문자 3번 연속 금지
  - 규칙에 어긋나면 **앱이 기동되지 않고** 콘솔에 이유가 나온다. 첫 로그인 때 비밀번호를 바꾸게 된다
  - 콘솔에 `초기 관리자 계정을 만들었습니다` 가 나오면 **mirae.env 에서 `MIRAE_INIT_ADMIN_PASSWORD` 줄을 지운다** (비밀번호가 파일에 남지 않게)
- **운영(prod)**: 실행 스크립트가 `set -a; source ~/.mirae/mirae.env; set +a` 로 환경변수에 넣은 뒤 실행 (T08-03)
- **빌드 시 Redis 필요**: `./gradlew build` 의 Redis 통합 테스트가 로컬 Redis(15번 DB)를 사용한다. 꺼져 있으면 테스트 실패 → macOS `brew services start redis` / Windows [10-dev-environment.md](10-dev-environment.md) 2.3

---

## 3. Git 설정 (권장)

전역 설정이 회사 계정(`user.email`)으로 되어 있어, 개인 포트폴리오 저장소에는 **저장소 단위로 개인 계정을 지정**하는 것을 권장합니다.
```bash
cd ~/project/mirae-hair-lounge
git config user.name  "본인 GitHub 이름"
git config user.email "본인 GitHub 이메일 (또는 GitHub noreply 주소)"
```

---

## 4. 운영 배포 절차 (T08-03 에서 스크립트화 예정)

1. 빌드: `./gradlew clean bootJar` → `build/libs/mirae-erp-{버전}.jar`
2. 설치 위치로 복사: `~/mirae/app/mirae-erp.jar`
3. 실행 스크립트 `~/mirae/bin/start.sh`
   ```bash
   set -a; source ~/.mirae/mirae.env; set +a
   exec java -Xms256m -Xmx512m -jar ~/mirae/app/mirae-erp.jar --spring.profiles.active=prod
   ```
4. 자동 실행: `~/Library/LaunchAgents/com.hairlounge.mirae.plist` (로그인 시 시작, 비정상 종료 시 재시작)
5. 업데이트: 새 jar 교체 → 서비스 재시작 → Flyway가 스키마 자동 반영 (**교체 전 백업 필수**)
6. 접속: 브라우저에서 `http://127.0.0.1:8080` (바탕화면 바로가기)

### 백업
- `~/mirae/bin/backup.sh`: `pg_dump -Fc mirae` → `openssl enc -aes-256-cbc -pbkdf2` 암호화 → `~/.mirae/backup/mirae-YYYYMMDD.dump.enc`
- launchd 로 매일 1회(예: 21:00) 실행, 30일 경과분 삭제, 외부 위치로 사본 복사
- 복구 테스트: 월 1회 `pg_restore` 로 테스트 DB에 복원해 확인

### 운영 PC 보안 체크
- [ ] FileVault(디스크 암호화) 켜기
- [ ] 화면 잠금 5분, OS 계정 비밀번호
- [ ] macOS 방화벽 켜기 (앱/DB/Redis는 127.0.0.1 바인딩)
- [ ] 잠자기 설정: 업무 시간 중 잠자기 방지(전원 연결 시)
- [ ] UPS 또는 노트북 배터리 (정전 시 DB 손상 방지)

---

## 5. Windows PC 에서 운영할 경우 (참고)

> 윈도우 PC 에서 **개발**하는 방법은 [10-dev-environment.md](10-dev-environment.md). 아래는 운영 설치 참고다.

| 항목 | 방법 |
|---|---|
| JDK | Amazon Corretto 25 MSI 설치 |
| PostgreSQL | EDB 공식 설치 프로그램 (서비스 자동 등록) |
| Redis | 공식 Windows 빌드가 없음 → **Memurai**(Redis 호환) 또는 WSL2 Ubuntu에 Redis 설치 |
| 자동 실행 | WinSW 로 jar 를 Windows 서비스 등록 |
| 백업 | 작업 스케줄러 + `pg_dump` 배치 파일 |
| 디스크 암호화 | BitLocker |

---

## 6. 외부(휴대폰/매장 밖) 접속이 필요해지면

- 포트포워딩으로 인터넷에 직접 여는 것은 **권장하지 않음** (ISMS 관점 고위험)
- 권장: **Tailscale 등 VPN** 으로 본인 기기만 접근 + 앱 HTTPS 적용 + `server.address` 를 VPN 인터페이스로 제한
- 이 경우 C-4(전송 구간 암호화), 쿠키 `Secure` 속성을 반드시 활성화
