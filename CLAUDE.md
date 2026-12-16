# CLAUDE.md — 미래미용마트 ERP 프로젝트 작업 규칙

> 이 파일은 AI(Claude)가 이 저장소에서 작업할 때 **항상 먼저 읽고 지켜야 하는 규칙**입니다.
> 이 프로젝트의 코드는 AI가 작성하고, 사람(검토자)은 검토합니다.
> 기능 개발의 구체적인 절차는 `.claude/skills/dev-task/SKILL.md` (범용 절차 — 이 프로젝트의 값은 11장 "프로젝트 설정") 를 따릅니다.
> **AI 개발 하네스는 3층**: `.claude/harness/`(범용) · `.claude/stacks/spring-boot4-mybatis-pg/`(스택 공통) · `.claude/project/`(이 프로젝트) — 설명: `.claude/harness/README.md`
> 아래 ★ 세 지침은 매 대화에 자동으로 함께 읽힌다 (건너뛸 수 없음). 나머지는 8장 "작업 유형별 필수 지침" 표대로 읽는다. 우선순위: 이 파일 > project > stacks > harness.

@.claude/harness/principles.md
@.claude/project/00-harness.md
@.claude/project/01-invariants.md

---

## 1. 프로젝트 개요

| 항목 | 내용 |
|---|---|
| 서비스명 | 미래미용마트 ERP (mirae-hair-lounge) |
| 회사 | 미래미용마트 — 미용기구 도매업 (1인 기업, 신규 창업) |
| 고객 | 미용실 (파마기기, 파마약, 리무버, 가위 등 판매) |
| 목적 | 상품·거래처·판매·재고를 한 곳에서 관리하는 **가볍고 운영하기 쉬운** ERP |
| 범위 원칙 | 결제(PG) 등 무거운 기능은 제외, 작은 단위부터 시작하여 확장 |
| 운영 환경 | 개인 PC 설치 운영 (개발 시에는 localhost 일반 스프링 프로젝트로 실행) |
| 개발 PC | **맥북 + 집 윈도우 PC 2대**에서 같은 저장소로 번갈아 작업 (2026-12-08 사용자 지시) — 준비·인수인계 절차 `docs/10-dev-environment.md`. 명령은 OS 별로 11장 "프로젝트 설정" 을 따른다 (윈도우의 Claude Code 는 Git Bash 로 실행). **개발에 필수인 비밀 값은 없다** (T11-01·02 에서 JWT·Redis 삭제, 2026-12-16 — 이전 2026-12-08 지시의 "PC 마다 `mirae.env` 를 먼저 만든다" 는 더 이상 필요 없음). 저장소 밖 `~/.mirae/mirae.env` 는 선택 — 최초 관리자 등 개인 설정을 둘 때만 쓰고, Git 으로 넘어가지 않으므로 PC 마다 따로다 (값 출력 금지). 회사 정보 등 공개 설정은 `application.yml` 이라 따로 만들 필요 없음 |
| 저장소 | https://github.com/choi-mincheol/mirae-hair-lounge |

AI의 역할: 15년차 기획/개발자 관점으로 **효율적인 개발·운영, 편리한 사용성**을 고민하며 기획과 개발을 진행한다.

**운영 방식 (2026-12-02 사용자 지시)**: 이 프로젝트는 포트폴리오로 끝내지 않고 **AI 가 계속 개발·유지보수**한다. 저장소의 규칙(이 파일)·절차(SKILL.md)·3층 지침(`.claude/harness/`·`stacks/`·`project/`)·자동 가드 테스트가 AI 의 작업 하네스다. 범용·스택 층은 회사 프로젝트 등 다른 프로젝트에도 재사용한다 (2026-12-02 사용자 지시 — 범용·스택 층에 이 프로젝트 정보를 넣지 않는다). 하네스가 실제 코드와 어긋나지 않게 유지하는 것도 작업 범위에 포함된다.

---

## 2. 반드시 지킬 것 (절대 규칙)

1. **답변은 항상 한글로** 한다.
2. 코드에는 **동작과 의도를 설명하는 자세한 주석을 한글로** 작성한다.
3. 사용자의 **명시적인 지시 없이는 절대로 Git에 푸시하지 않는다.** **커밋도 사용자가 변경 내용을 확인하고 지시한 뒤에만** 한다 — task 를 마치면 커밋하지 않은 채(스테이징까지) 보고하고, 사용자가 IntelliJ 로컬 변경(Commit 창)에서 diff 를 본 뒤 "커밋해" 라고 하면 커밋한다 (2026-12-16 사용자 지시 — 커밋하면 바뀐 내용을 보기 어려움). 푸시는 그 뒤 또 지시를 받아서
4. 사용자의 명시적인 지시 없이는 **Spring Boot 버전과 Java 버전을 변경하지 않는다.**
5. 작업 마무리는 **빌드 성공 확인**(`./gradlew clean build`)까지 하고, **AI 는 서버를 직접 띄우지 않는다.** 사용자가 **IntelliJ 에서 `MiraeApplication` 을 실행해** 화면/응답을 직접 눈으로 확인할 수 있도록 확인 방법을 안내한다. (2026-12-01 사용자 지시로 정정 — 이전: AI 가 bootRun 으로 기동 후 켜 둔 채 보고)
   - 안내 내용: IntelliJ 에서 `MiraeApplication` 실행(local 프로파일, `127.0.0.1:8080`) → 콘솔에서 확인할 로그 → 접속 URL·확인할 화면/동작과 기대 결과 → 로그인 정보 위치 → 종료 방법(IntelliJ Stop 한 번)
   - **확인은 화면에서 할 수 있는 것만 안내한다** (2026-12-03 사용자 지시): 개발자 도구 콘솔에서 API 를 직접 호출하거나 API 주소를 주소창에 여는 방식으로 확인하게 하지 않는다. 화면이 아직 없는 task(API·스키마만)는 "직접 확인: 해당 없음 — 화면 task({TaskID}) 완료 후 화면에서 안내" 로 보고하고, 화면 task 를 마칠 때 그 메뉴 전체(앞선 API task 기능 포함)를 화면에서 확인하는 방법을 안내한다
   - 앱은 개발용 embedded PostgreSQL 18 을 스스로 띄운다 (PostgreSQL 미설치 가능, `global/config/devdb/LocalDevDatabaseConfig`). 다른 외부 서버는 필요 없다 (Redis 는 T11-02 에서 삭제)
   - 서버 종료는 IntelliJ Stop(한 번)·Ctrl+C·SIGTERM — embedded PostgreSQL 도 함께 종료된다. (Stop 연타·`kill -9`·`taskkill /F` 금지: DB 프로세스가 남음)
   - AI 의 동작 검증은 자동 테스트(`@SpringBootTest` 랜덤 포트 통합 테스트 포함)로 한다. `bootRun` 으로 개발 서버를 띄워 확인하지 않는다
   - **prod 프로파일 기동, jar 운영 배포는 명시적 지시가 있을 때만** 한다.
6. 코드를 수정하기 전에 **계획과 변경 대상 파일을 먼저 보여주고 승인**을 받는다.
7. **한 번에 한 가지 기능만 작게** 변경한다.
8. 기능을 추가하거나 고치면 **테스트도 함께 작성**한다.
9. **테스트를 삭제하거나 비활성화(@Disabled 등)해서 빌드를 통과시키지 않는다.**
10. **새 의존성 추가, DB 스키마 변경, 보안 설정 변경은 먼저 승인**을 받는다.
    - "이어서 진행해줘" 같은 포괄 지시는 이 승인으로 보지 않는다. 여러 task 를 일괄 진행 중이라도 승인 항목이 나오면 그 부분만 보류하고, 무엇을 왜 바꾸는지(현재 동작·문제·바뀌는 코드·안 바꾸면 어떻게 되는지)를 쉽게 설명한 뒤 명시적 "승인" 을 받는다 (2026-12-03 사용자 피드백 — 두 PC 의 AI 가 같이 지키도록 메모리에서 옮김, 2026-12-08)
11. **비밀번호, API 키, JWT 시크릿 같은 비밀 값은 코드나 저장소에 넣지 않는다.** (환경변수 / 저장소 밖 파일로 주입)
12. **ISMS 보안 관점에서 문제가 되는 부분은 문제가 없도록 변경**하여 개발한다. (`docs/05-security-isms.md` 체크리스트 준수)

---

## 3. 기술 스택

| 구분 | 기술 | 비고 |
|---|---|---|
| Language | Java 25 (Amazon Corretto 25) | 변경 금지 |
| Framework | Spring Boot (LTS 성격의 GA 버전) | 버전 확정 후 변경 금지 — 아래 6장 참고 |
| Build | Gradle (Wrapper 사용, Groovy DSL) | groupId: `com.hairlounge.mirae` |
| Frontend | Thymeleaf + Vanilla JavaScript | 별도 프론트 서버 없음, 외부 CDN 미사용 |
| Persistence | MyBatis | SQL은 XML Mapper에 작성 |
| Security | Spring Security (서버 세션 로그인) | 세션 쿠키 `MIRAE_SID`(HttpOnly·SameSite=Strict), CSRF 쿠키 — T11-01 에서 JWT 대체 (2026-12-16 승인) |
| DB | PostgreSQL | |
| Session Storage | PostgreSQL (Spring Session JDBC) | 로그인 세션 `spring_session` — T11-01 (Redis 는 T11-02 에서 제거) |
| Test | JUnit 5, AssertJ, Mockito, Spring Security Test | |

- **Lombok은 사용하지 않는다.** DTO는 Java `record`를 사용한다. (도입하려면 승인 필요)
- 정적 리소스(CSS/JS)는 **모두 저장소 내부에 둔다.** (개인 PC 오프라인 운영 + 외부 스크립트 공급망 위험 차단)

---

## 4. 프로젝트 구조 (패키지 규칙)

```
com.hairlounge.mirae
├─ MiraeApplication.java
├─ global/                  # 도메인 공통
│  ├─ config/               # Security, 인증, MyBatis, Web 설정
│  ├─ security/             # 세션 만료·비밀번호 변경 강제 필터, 인증/인가 실패 핸들러, 로그인 사용자 정보
│  ├─ error/                # ErrorCode, BusinessException, GlobalExceptionHandler(ProblemDetail)
│  ├─ common/               # 페이징 요청/응답, 공통 응답 유틸
│  ├─ audit/                # 감사 로그
│  └─ util/                 # 마스킹 등 유틸
└─ domain/
   └─ {도메인}/             # auth, user, product, customer, sales, inventory, dashboard ...
      ├─ api/               # REST 컨트롤러 (@RestController, /api/v1/**)
      ├─ web/               # 화면 컨트롤러 (@Controller, Thymeleaf 뷰 반환)
      ├─ service/           # 비즈니스 로직, 트랜잭션 경계
      ├─ mapper/            # MyBatis Mapper 인터페이스
      ├─ domain/            # 도메인 모델 (DB 매핑 객체, enum)
      └─ dto/               # 요청/응답 record

src/main/resources
├─ application.yml / application-local.yml / application-prod.yml
├─ db/migration/            # 스키마 마이그레이션 SQL (V{번호}__{설명}.sql)
├─ mapper/{도메인}/          # MyBatis XML
├─ templates/{도메인}/       # Thymeleaf 화면, layout/ fragments/ 공통
└─ static/css, static/js/{common|도메인}/
```

---

## 5. 코딩 규칙

### 5.1 API 규격 (RESTful)
- URI는 **복수형 명사**, **동사 금지**, kebab-case. 예) `/api/v1/members/{memberId}`, `/api/v1/sales-orders`
- 조회 `GET`, 생성 `POST`, 전체 수정 `PUT`, 부분 수정 `PATCH`, 삭제 `DELETE`
- 생성 성공 → **201 + Location 헤더**, 본문 없는 성공 → **204**
- 오류는 상태 코드를 구분(**400, 401, 403, 404, 409, 500**)하고 **ProblemDetail(RFC 9457)** 형식으로 응답
- 목록 조회는 `page`, `size`, `sort` 쿼리 파라미터와 공통 페이지 응답(`content`, `page`, `size`, `totalElements`, `totalPages`)을 사용
- 상세 명세: `docs/04-api-spec.md`

### 5.2 Java / Spring
- 생성자 주입만 사용 (필드 주입 금지)
- 트랜잭션은 Service 계층에서 선언 (`@Transactional`, 조회는 `readOnly = true`)
- Controller는 요청 검증(`@Valid`)과 응답 변환만, 비즈니스 로직은 Service에
- 예외는 `BusinessException(ErrorCode)` 로 던지고 `GlobalExceptionHandler` 에서 ProblemDetail로 변환
- 금액은 `BigDecimal`(DB `NUMERIC(12,0)`, 원 단위), 일시는 `LocalDateTime`/`OffsetDateTime`

### 5.3 MyBatis
- Mapper XML 위치는 `src/main/resources/mapper/{도메인}/*.xml` (`mybatis.mapper-locations: classpath*:mapper/**/*.xml` — `classpath*:` 필수)
- **`#{}` 바인딩만 사용**, `${}` 사용 금지 (SQL Injection 방지). 정렬 컬럼처럼 불가피한 경우 **화이트리스트 enum** 으로 변환 후 사용
- 테이블/컬럼은 snake_case, Java는 camelCase (`map-underscore-to-camel-case: true`)
- 마스터 데이터(상품/거래처/사용자)는 물리 삭제 대신 **논리 삭제**(`is_deleted`) 또는 상태값 사용

### 5.4 화면 (Thymeleaf + JS)
- 출력은 `th:text` 사용 (자동 이스케이프), `th:utext` 금지
- 화면은 Thymeleaf로 골격을 그리고, 데이터 조회/저장은 `static/js/common/api.js`(fetch 래퍼)로 REST API 호출
- 모든 변경 요청(POST/PUT/PATCH/DELETE)에는 CSRF 헤더를 포함 (api.js가 처리 — 토큰은 layout 의 `<meta name="_csrf">`)
- 화면은 `templates/fragments/layout.html` 의 조각(head·topbar·sidebar·scripts)을 `th:replace` 로 조립한다 (예시: `templates/dashboard/index.html`)
- CSP(`script-src/style-src 'self'`) 적용 중: 인라인 `<script>`·`<style>`·`style=""`·`onclick` 등 금지, 동작은 `static/js/{도메인}/*.js` 에서 `addEventListener` 로 연결
- JS 에서 `innerHTML`·`eval` 금지, 문구는 `textContent` / 알림은 `notify.success|info|error`
- 위 규칙은 **`TemplateSecurityRulesTest` 가 빌드 시 검사**한다 (위반 시 빌드 실패)

### 5.5 주석
- 클래스: 역할과 책임, 관련 문서(기능 ID) 를 한글로 기술
- 메서드: 동작, 의도, 예외 상황, 비즈니스 규칙을 한글로 기술
- 복잡한 SQL에는 XML 주석으로 조회 의도를 기술

---

## 6. 승인이 필요한 항목 (작업 전 반드시 확인)

| 항목 | 예시 |
|---|---|
| 새 의존성 추가 | Flyway, 테스트용 임베디드 DB, Lombok, 화면 라이브러리 등 |
| DB 스키마 변경 | 테이블/컬럼/인덱스/제약조건 추가·변경·삭제 (마이그레이션 SQL 추가) — **신규 테이블은 `docs/tables/{테이블명}.md` 에 테이블 명세서 + DDL 문서를 반드시 함께 작성**, 변경 시 문서도 갱신 (2026-12-01 사용자 지시, `TableDocsCoverageTest` 가 누락·DDL 불일치 시 빌드 실패) |
| 보안 설정 변경 | SecurityConfig, 권한 매트릭스, 토큰 정책, CORS/CSRF/보안 헤더 |
| 버전 변경 | Spring Boot, Java, Gradle (원칙적으로 금지, 지시 시에만) |
| Git 푸시 | 커밋 후 푸시 여부는 매번 사용자 지시로만 |

### 확정된 버전 (승인 이력)
> 확정되면 아래에 기록하고 이후 변경하지 않는다.

- Java: 25 (확정)
- Spring Boot: **4.1.3** (2026-11-27 사용자 승인)
- 승인된 추가 의존성: Flyway(flyway-core, flyway-database-postgresql), zonky embedded-postgres(테스트 전용) (2026-11-27 사용자 승인)
- T00-04 의존성 (2026-12-01 사용자 승인): mybatis-spring-boot-starter 4.1.0, postgresql(JDBC, Boot 관리), spring-boot-starter-flyway(Boot 4 에서 flyway-core 자동 설정에 필요, flyway-core 포함), mybatis-spring-boot-starter-test 4.1.0, embedded-postgres 2.2.2 + embedded-postgres-binaries-bom 18.7.0(PostgreSQL 18 로 고정) + darwin-arm64v8 바이너리(Apple Silicon 네이티브)
- T00-05 의존성 (2026-12-01 사용자 승인): spring-boot-starter-data-redis(Lettuce, Boot 관리), spring-boot-starter-data-redis-test — **T11-02 에서 삭제** (2026-12-16 승인)
- T01-02 의존성 (2026-12-01 사용자 승인): spring-security-oauth2-jose (JWT, Boot 관리 버전) — 최초 계획의 jjwt 대신 (Jackson 2 의존·버전 직접 관리 회피). JWT 시크릿 `MIRAE_JWT_SECRET` 필수(없거나 256bit 미만이면 기동 실패) — **T11-01 에서 삭제** (2026-12-16 승인, 시크릿 불필요)
- 비밀 값 주입(local): 앱이 저장소 밖 `~/.mirae/mirae.env` 를 `spring.config.import` 로 직접 읽음 (2026-12-01 사용자 승인) — IntelliJ 환경변수 설정 불필요
- embedded-postgres 사용 범위: 테스트 + **로컬 개발 실행** (2026-12-01 사용자 승인) — 의존성 범위 `testAndDevelopmentOnly`(+ `compileOnly`): IntelliJ 실행·`bootRun`·테스트에는 포함, 운영 jar(bootJar)는 자동 제외. 운영 소스의 개발 DB 설정은 `@Profile("local")` + `@ConditionalOnClass` + `mirae.dev-db.enabled` 로 운영에서 비활성
- T03-01 (2026-12-03 사용자 승인): **DB 스키마 V3** — `product_category`·`product`·`product_sku`(상품 + 옵션 2단 구조, 옵션 = 재고 단위, 옵션 코드 `상품코드-순번`) + 기본 카테고리 8개 / **보안 설정** — M03 변경 요청(POST·PUT·PATCH·DELETE `/api/v1/product-categories/**`, `/api/v1/products/**`)을 `SecurityConfig` URL 규칙에서도 ADMIN 으로 제한 (조회는 로그인 사용자)
- T04-01 (2026-12-03 사용자 승인): **DB 스키마 V4** — `customer` 테이블 + `customer_code_seq` 시퀀스(코드 `C-0001` 채번), 사업자번호 부분 유일 인덱스 / 결정: 원문 연락처 조회(`unmask`)는 로그인 사용자 누구나, `audit_log`(T08-01) 전까지 애플리케이션 로그에 기록
- T05-01 (2026-12-03 사용자 승인): **DB 스키마 V5** — `inventory`(옵션당 1행, 수량 0 이상)·`inventory_transaction`(재고 원장, 판매 건·조정 사유 CHECK) + 기존 옵션 재고 행 채움 / 결정: ① 재고 이력은 앱 계정의 `UPDATE`·`DELETE` 권한 회수(수정·삭제 불가, 정정은 반대 방향 조정) ② 재고 금액(매입가 기준, 관리자)은 T05-04 화면 때
- T04-02 (2026-12-03 사용자 승인): **보안 설정** — M04 상태 변경·삭제(PATCH·DELETE `/api/v1/customers/**`)를 `SecurityConfig` URL 규칙(`CUSTOMER_MENU_APIS`)에서도 ADMIN 으로 제한 (조회·등록·수정은 로그인 사용자, S-042)
- T06-01 (2026-12-08 사용자 승인): **DB 스키마 V6** — `doc_sequence`(일자별 문서번호 채번)·`sales_order`(판매, DRAFT→CONFIRMED→CANCELED, 공급가액+세액=합계 CHECK)·`sales_order_item`(품목 스냅샷, 같은 판매 같은 옵션 1줄, DRAFT 삭제 시 CASCADE) / 결정(추천안): 판매번호 판매일 기준, 판매일 1년 전~30일 후, 같은 옵션·같은 단가 줄 합산(다르면 400), 단가 직접 입력 허용 + 감사 로그 전까지 애플리케이션 로그
- T08-01 (2026-12-08 사용자 승인): **DB 스키마 V7** — `audit_log`(감사 로그, 행위 13종 CHECK — `CHANGE_PASSWORD` 추가, 대상 종류 9종 CHECK, 상세 JSONB 객체만, 앱 계정 `UPDATE`·`DELETE` 회수) / 결정(추천안): ① 범위 분할 — 1부(사용자 관리·본인 비밀번호 변경·개인정보 원문 조회·판매), 2부 T08-01b(상품·카테고리·옵션·거래처 변경, 재고 입고·조정) ② 변경은 업무와 같은 트랜잭션(`MANDATORY`), 원문 조회는 별도 트랜잭션(`REQUIRES_NEW`) + 기록 실패 시 원문 미제공 ③ 상세는 바뀐 항목만 전·후 + 대상 식별 정보, 개인정보 마스킹, 비밀번호·해시·토큰 금지 ④ 한 요청 한 줄(역할 변경 > 잠금 해제 > 수정) ⑤ 기존 애플리케이션 로그 유지. 3년 보관·정리(F-SYS-04)는 범위 밖
- T08-02 (2026-12-08 사용자 승인): **보안 설정** — 감사 로그 조회 API(`/api/v1/audit-logs`, `/api/v1/audit-logs/**`)를 `SecurityConfig` URL 규칙에서도 ADMIN 으로 제한 (S-042 — 일반 사용자에게 400 대신 403) / 결정(추천안): 감사 로그만(접속기록은 T08-02b), 기본 기간 최근 7일·최대 3개월, 사용자 필터는 아이디 정확히 일치, 상세는 대화상자, 감사 로그 조회 자체는 기록하지 않음
- T08-02b (2026-12-08 사용자 승인): **보안 설정** — 접속기록 조회 API(`/api/v1/login-histories`, `/api/v1/login-histories/**`)를 `SecurityConfig.SYSTEM_MENU_APIS`(ADMIN)에 추가 / 결정(추천안): 없는 아이디로 시도한 기록만 아이디 마스킹, 기본 기간 최근 30일·최대 3개월, 반복 실패 = 기간 안 실패 횟수 ≥ 잠금 기준(`max-failed-attempts`) 아이디별, 토큰 재사용은 1건이라도 경고, 실패 사유는 관리자 화면에 한글 표시, IP 필터(정확히 일치), 조회·점검 완료 기록은 하지 않음
- T09-01 (2026-12-09 사용자 승인 — "계획 승인하니까 T09-01b 까지 전부 진행"): **DB 스키마 V8** — `receipt`(수금, 금액 > 0·방법 4종 CHECK, 논리 삭제) + `audit_log` 대상 종류 CHECK 에 `RECEIPT` 추가 / **보안 설정** — 수금 삭제(`DELETE /api/v1/receipts/**`)를 `SecurityConfig.RECEIPT_MENU_APIS` 로 ADMIN 제한 (조회·등록은 로그인 사용자) / 결정(추천안): 범위 분할(API·스키마 → 화면 T09-01b), 선수금 허용, 수금일 1년 전~오늘, 거래중지 거래처 수금 가능, 기준일 계산은 취소·삭제 시점 무시, 현황은 판매·수금 있는 거래처(기본 잔액 ≠ 0), 수정 없음(삭제 후 재등록), 삭제 사유 없음, 금액 상한 = 판매 합계 상한
- T11-01~03 (2026-12-16 사용자 승인 — "1. 03 까지 진행 할 것" + 세 항목 각각 "승인"): 사용자 2~3명 규모라 **JWT + Redis 를 걷어내고 서버 세션 로그인**으로 전환, 기존 코드는 주석 처리 없이 삭제 / ① **의존성** — `spring-boot-starter-session-jdbc` 추가, `spring-security-oauth2-jose`(T11-01)·Redis 의존성(T11-02) 삭제 ② **DB 스키마 V9** — `spring_session`·`spring_session_attributes`(Spring Session JDBC 공식 스키마), `login_history` 이벤트 CHECK 에서 `TOKEN_REUSE` 제거 ③ **보안 설정** — 세션 기반 인증(세션 쿠키 `MIRAE_SID` HttpOnly·SameSite=Strict, 세션 고정 방지, 유휴 30분·절대 12시간·동시 2개, 토큰 재발급 API 삭제), 불변 규칙 변경, 세션 ID DB 원문 저장 수용 / 결정: 로그인 요청 제한은 앱 메모리(T11-01 로 앞당김), CSRF 는 쿠키 저장소 유지(로그인 화면에 세션 없음), 세션 쿠키 속성은 코드(`AuthConfig#sessionCookieSerializer` — yml 은 MockMvc 에서 미적용, S-045)
- Git 커밋 작성자: 개인 계정 (저장소 로컬 설정, 회사 계정 사용 금지)
- Lombok: **미사용 확정** (2026-11-27 사용자 승인) — DTO·값 객체는 `record`, 그 외 클래스는 생성자/접근자를 직접 작성
  - 이유: Java 25 `record` 로 대체 가능, javac 내부 API 의존으로 인한 신규 JDK 호환성 위험, 의존성 최소화(공급망), 생성 코드가 숨지 않아 검토 용이, `@Data`/`@ToString` 으로 인한 민감정보 로그 노출 방지(ISMS L-4)

---

## 7. 테스트 규칙

- Service: JUnit 5 + Mockito 단위 테스트 (정상/예외 케이스 모두)
- Controller: `@WebMvcTest` + Spring Security Test (상태 코드, Location 헤더, ProblemDetail, 권한)
- Mapper: 실제 PostgreSQL 기반 테스트 — `@MybatisTest` + `@AutoConfigureTestDatabase(replace = NONE)` + `@UseEmbeddedPostgres` (예시: `support/db/MybatisMapperTest`)
- 앱 전체를 띄우는 `@SpringBootTest` 에도 `@UseEmbeddedPostgres` 를 붙인다. (`@WebMvcTest` 는 DB 불필요)
- 로그인이 필요한 흐름 테스트는 실제 로그인 API 로 세션 쿠키를 받는다 (`support/auth/TestSessions`). 빌드에 외부 서버(Redis 등)는 필요 없다 (T11-02)
- 테스트 메서드명은 한글 `@DisplayName` 으로 의도를 기술
- 빌드 확인 명령: `./gradlew clean build` (테스트 포함). 실패 시 원인을 고친다 — 테스트 삭제/비활성화 금지
- 빌드 후 **테스트 실행 기록 HTML** 을 남긴다: `./gradlew testRecord -PtaskId={TaskID} -Pchanged=... -Pfailures=... -Pnotes=...` → `docs/test-reports/{TaskID}.html` (2026-12-01 사용자 지시 — 검토자가 실제 실행 결과를 눈으로 확인)
  - **작업 중 의도하지 않게 실패한 테스트의 원인·조치(`failures`)도 반드시 기록**한다. 최종 결과에는 남지 않는 중간 실패 이력이다. 없었으면 "없음" 으로 기록

---

## 8. 작업 절차 (요약 — 상세는 SKILL.md)

1. `docs/07-roadmap.md` 에서 대상 task 확인 → 관련 메뉴 문서(`docs/menus/`) 확인 → **아래 "작업 유형별 필수 지침" 을 읽는다**
2. **계획 + 변경 대상 파일 목록 + 승인 필요 항목**을 제시하고 승인 대기
3. 승인 후 `feature/{TaskID}-{요약}` 브랜치에서 구현 (기능 1개만, 지침의 공통 부품·레시피·본보기를 따른다)
4. 테스트 작성 → `./gradlew clean build` 성공 확인 → **사용자에게 IntelliJ `MiraeApplication` 실행 후 육안 확인 방법 안내** (AI 는 서버를 띄우지 않음)
   - 예상과 다른 실패 → **먼저 문제 해결 모음 검색** (`grep -rn "핵심 단어" .claude/stacks/ .claude/project/troubleshooting/`), 새 원인이면 스택 일반은 `S-`, 이 프로젝트 고유는 `P-` 로 추가
5. `docs/tasks/{TaskID}.md` 작업 기록 작성, 로드맵 상태 갱신, **지침 갱신** (`.claude/harness/maintenance.md` — 같은 커밋)
   - **화면·기능이 바뀌면 사용 설명서(`templates/help/index.html`)의 그 메뉴 절도 같은 커밋에서 갱신**한다 (2026-12-11 사용자 지시 — 새 메뉴는 `HelpCoverageTest` 가 절 누락 시 빌드 실패, 규칙 `docs/menus/M10-help.md` 3장)
6. 변경 파일을 명시적으로 `git add` (스테이징) 하고 비밀 값 0건 확인 — **커밋하지 않는다**
7. **완료 보고** 후 사용자가 변경 내용을 확인하고 지시하면 task 단위 커밋 (Conventional Commits, 한글 메시지, `[TaskID]` 포함), 푸시는 다시 지시가 있을 때만 (2026-12-16 사용자 지시)

### 작업 유형별 필수 지침 (`.claude/`)
> ★(`harness/principles.md`, `project/00-harness.md`, `project/01-invariants.md`)는 이미 자동으로 읽혀 있다. 아래는 해당 작업 전에 **반드시 읽고**, 계획서의 **"참고한 지침"** 에 파일명을 적는다.

| 작업 유형 | 반드시 읽을 지침 |
|---|---|
| 모든 코드 작업 (공통) | `project/02-structure.md`, `project/03-common-parts.md`, `project/04-testing.md` |
| 새 메뉴·화면·API (CRUD) | 공통 + `project/recipes/new-menu.md` (완료 체크리스트까지) |
| 테이블 추가·변경 (승인 필요) | 공통 + `project/recipes/new-table.md` |
| 설정값·의존성 추가 (의존성은 승인 필요) | 공통 + `project/recipes/config-deps.md` |
| 인증·보안·세션·CSRF 코드 수정 (승인 필요) | 공통 + `project/01-invariants.md` 재확인 + `stacks/spring-boot4-mybatis-pg/troubleshooting/security-web.md` + `stacks/spring-boot4-mybatis-pg/patterns.md` 3장 + `docs/02-architecture.md` 4장 |
| 프로젝트 지침에 없는 영역의 설계 | 공통 + `stacks/spring-boot4-mybatis-pg/patterns.md` |
| 버그 수정 | 공통 + 문제 해결 모음 검색 (먼저 — `stacks/…/troubleshooting/`, `project/troubleshooting/`) |
| 문서·지침만 수정 | `harness/maintenance.md` (3층 분류·갱신 규칙) |
| 빌드·테스트 실패 (작업 중 언제든) | `stacks/spring-boot4-mybatis-pg/troubleshooting/README.md`, `project/troubleshooting/README.md` |

### 커밋 메시지 형식
```
{type}({scope}): {한글 요약} [{TaskID}]

- 변경 내용 1
- 변경 내용 2
```
type: `feat`, `fix`, `docs`, `test`, `refactor`, `chore`, `build`

---

## 9. 작업 완료 보고 형식

작업이 끝나면 반드시 아래 5가지를 보고한다.

1. **변경한 파일과 이유**
2. **실행한 빌드/테스트 명령과 결과** — 테스트 실행 기록 HTML `docs/test-reports/{TaskID}.html` 포함 (2026-12-01 사용자 지시)
3. **검토자가 특히 확인해야 할 부분**
4. **확인하지 못했거나 남은 문제**
5. **직접 확인 방법** — IntelliJ 에서 `MiraeApplication` 실행 → 콘솔 확인 로그, 접속 URL, 확인할 화면/동작과 기대 결과, 로그인 정보 위치, 종료 방법 (화면에서 확인 가능한 것만 — 화면이 없는 task 는 "해당 없음, 화면 task 에서 안내", 2026-12-03 사용자 지시)

---

## 10. 문서 위치

| 문서 | 경로 |
|---|---|
| 문서 목차 | `docs/README.md` |
| **하네스 ① 범용 (원칙·유지보수 규칙·템플릿)** | `.claude/harness/` (설명: `.claude/harness/README.md`) — 다른 프로젝트에 재사용 |
| **하네스 ② 스택 (Spring Boot 4·MyBatis·PostgreSQL 공통 패턴·함정 S-)** | `.claude/stacks/spring-boot4-mybatis-pg/` — 같은 스택 프로젝트에 재사용 |
| **하네스 ③ 프로젝트 (구조·공통 부품·불변 규칙·레시피·고유 함정 P-)** | `.claude/project/` (목차: `.claude/project/README.md`) |
| 작업 절차 (범용) | `.claude/skills/dev-task/SKILL.md` |
| 요구사항 / 추천 기능 | `docs/01-requirements.md` |
| 아키텍처 / 인증 흐름 | `docs/02-architecture.md` |
| DB 설계 (개념 / ERD) | `docs/03-database.md` |
| DB 테이블 정의서 (설계 기준) | `docs/08-table-spec.md` |
| **생성된 테이블 명세서 · DDL** | `docs/tables/{테이블명}.md` (목록: `docs/tables/README.md`) |
| API 명세 | `docs/04-api-spec.md` |
| 보안(ISMS) 체크리스트 | `docs/05-security-isms.md` |
| 개인 PC 운영 가이드 | `docs/06-local-pc-operation.md` |
| **개발 환경 준비 · 두 PC(맥북·윈도우) 인수인계** | `docs/10-dev-environment.md` |
| 개발 로드맵 (Task 목록) | `docs/07-roadmap.md` |
| 공통 부품 정리 계획 (중복 코드 → 공통, T10-02~04) | `docs/11-common-parts-plan.md` |
| 메뉴별 기능 설계서 | `docs/menus/M01 ~ M09` |
| Task 작업 기록 | `docs/tasks/{TaskID}.md` (템플릿: `.claude/harness/templates/task-record.md`) |
| **테스트 실행 기록 (HTML)** | `docs/test-reports/{TaskID}.html` — `./gradlew testRecord -PtaskId=...` 로 생성 (목록: `docs/test-reports/README.md`) |

---

## 11. 프로젝트 설정 (하네스 매개변수)

> 범용 절차(`.claude/skills/dev-task/SKILL.md`)가 `{설정: 키}` 로 참조하는 이 프로젝트의 값.

| 키 | 값 |
|---|---|
| 작업 목록(로드맵) | `docs/07-roadmap.md` |
| 기능 설계 문서 | `docs/menus/Mxx-*.md` (+ 필요 시 `docs/03-database.md`, `docs/04-api-spec.md`, `docs/05-security-isms.md`) |
| 브랜치 형식 | `feature/{TaskID}-{요약}` (문서 작업은 `docs/{TaskID}-{요약}`) |
| 빌드·테스트 명령 | macOS: `caffeinate -i ./gradlew clean build` (긴 빌드 중 맥 잠자기 방지) / Windows(Git Bash): `./gradlew clean build` (전원 설정에서 절전 끄기) — 지금 OS 는 `uname -s` (`Darwin` / `MINGW…`) |
| 빌드 전제 | JDK 25 만 — PostgreSQL 설치 불필요(embedded 자동, 윈도우 바이너리 기본 포함), 외부 서버·필수 비밀 값 없음 (T11-02) |
| 테스트 실행 기록 | `./gradlew testRecord -PtaskId={TaskID} -Pchanged={이번 task 테스트 클래스,쉼표} -Pfailures={작업 중 실패 메모 파일} -Pnotes={추가 검증 메모 파일}` → `docs/test-reports/{TaskID}.html` + `docs/test-reports/README.md` 목록 (`gradle/test-record.gradle`). **직전 실행은 전체 clean build** (P-001) |
| 테스트 데이터 정리 확인 | 해당 없음 — 테스트 DB 는 실행마다 새 embedded PostgreSQL, 외부 저장소 없음 (T11-02 에서 Redis 삭제, P-003) |
| 작업 기록 위치 | `docs/tasks/{TaskID}.md` (템플릿 `.claude/harness/templates/task-record.md`), 목록 `docs/README.md` |
| 테이블 문서 규칙 | 신규·변경 테이블은 `docs/tables/{테이블명}.md` 명세 + DDL (양식 예: `docs/tables/app_user.md`) + `docs/tables/README.md` 목록 — `TableDocsCoverageTest` 가 강제 |
| AI 의 서버 기동 | **금지** (2026-12-01 사용자 지시) — 검증은 자동 테스트(필요하면 RANDOM_PORT 실제 서버 테스트) |
| 사람의 직접 확인 방법 | ① IntelliJ 에서 `MiraeApplication` 실행 — 실행 목록의 공유 구성 `MiraeApplication (local)`(`.run/`, T11-03) (local 프로파일, `127.0.0.1:8080`, 개발 DB 자동 기동) ② 콘솔 로그 확인 (`Started MiraeApplication`) ③ 접속 URL·확인할 화면/동작과 기대 결과 (**화면 조작으로만** — 콘솔 API 호출·API 주소 직접 열기 금지, 화면 없는 task 는 화면 task 에서 안내) ④ 로그인: 초기 관리자 `admin`(비밀번호는 사용자가 정함 — **대화에 쓰지 않는다**, 새 PC 의 빈 개발 DB 는 `~/.mirae/mirae.env` 초기 관리자 설정으로 생성 — `docs/10-dev-environment.md` 2.4) ⑤ 종료: IntelliJ Stop 한 번 (연타·`kill -9`·`taskkill /F` 금지) |
| 비밀 값 점검 대상 | `~/.mirae/mirae.env` 에 있는 **모든 값**(파일이 있을 때), 개발 비밀번호 — staged diff 에서 0건 (값을 출력하지 않고 개수만 확인: `while IFS='=' read -r k v \|\| [ -n "$k" ]; do [ -n "$v" ] && echo "$k: $(git diff --cached \| grep -cF -- "$v")"; done < ~/.mirae/mirae.env`) |
| 커밋 시점 | **사용자 확인 후** — task 를 마치면 스테이징까지만 하고 보고, 사용자가 IntelliJ 에서 diff 를 본 뒤 지시하면 커밋 (2026-12-16 사용자 지시). 작업 기록·로드맵의 커밋 칸은 커밋 후 채운다 |
| 운영 실행·배포 | prod 프로파일 기동·jar 배포는 명시적 지시가 있을 때만 |

