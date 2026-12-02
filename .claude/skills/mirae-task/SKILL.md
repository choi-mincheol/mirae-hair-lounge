---
name: mirae-task
description: 미래미용마트 ERP의 기능 개발 task(T00-01 같은 Task ID)를 계획→승인→구현→테스트→빌드→작업기록→커밋→완료보고 순서로 수행하는 절차. 사용자가 "T03-02 진행해줘", "상품 등록 기능 개발", "다음 task" 처럼 기능 개발·수정을 요청할 때 사용한다.
---

# mirae-task — 미래미용마트 ERP 기능 개발 절차

이 스킬은 `CLAUDE.md` 의 규칙을 **실제 작업 순서**로 풀어 놓은 것이다.
모든 단계는 한글로 소통하며, 단계를 건너뛰지 않는다.

---

## 0단계. 대상 task 파악

1. `docs/07-roadmap.md` 에서 요청에 해당하는 Task ID, 선행 task 완료 여부를 확인한다.
   - 사용자가 "다음 task" 라고 하면 상태가 `대기` 인 가장 앞 task를 고른다.
   - 선행 task가 끝나지 않았으면 그 사실을 먼저 알린다.
2. 해당 메뉴 문서(`docs/menus/Mxx-*.md`)에서 기능 ID(F-XXX-00), 업무 규칙, API, 권한, 테스트 시나리오를 읽는다.
3. 필요하면 `docs/03-database.md`, `docs/04-api-spec.md`, `docs/05-security-isms.md` 를 함께 확인한다.
4. 현재 코드 상태를 확인한다. (`git status`, 관련 패키지 구조)
5. **`CLAUDE.md` 8장 "작업 유형별 필수 지침" 표대로 `.claude/guides/` 의 지침을 읽는다** (00·01 은 이미 자동 로드). 계획의 "변경 대상 파일"은 레시피 표와 본보기 파일을 기준으로 잡는다. 읽은 지침은 1단계 계획서의 "참고한 지침" 에 적는다.

## 1단계. 계획 제시 및 승인 요청 (코드 수정 전 필수)

아래 형식으로 제시하고 **승인을 받기 전에는 파일을 수정하지 않는다.**

```markdown
## [T03-02] 상품 등록/조회 API — 작업 계획

### 목표
- (이번 task로 완성되는 것 1~3줄)

### 구현 내용
1. ...
2. ...

### 변경 대상 파일
| 구분 | 파일 | 내용 |
|---|---|---|
| 신규 | src/main/java/.../ProductApiController.java | 등록/조회 API |
| 수정 | ... | ... |
| 테스트 | src/test/java/.../ProductServiceTest.java | 정상/중복코드(409) |

### 참고한 지침
- `.claude/guides/...` (작업 유형별 필수 지침 — CLAUDE.md 8장 표) / 참고한 본보기 파일

### 승인 필요 항목
- [ ] DB 스키마 변경: (있으면 SQL 요약 / 없으면 "없음")
- [ ] 새 의존성: (있으면 좌표·이유 / 없으면 "없음")
- [ ] 보안 설정 변경: (있으면 내용 / 없으면 "없음")

### 테스트 계획
- (시나리오 목록)

### 범위 밖 (이번에 하지 않는 것)
- ...
```

- 한 task가 커 보이면 **더 작게 쪼개서** 제안한다. (한 번에 한 기능)
- 승인 필요 항목이 하나라도 있으면 명시적으로 "승인해 주세요" 라고 요청한다.

## 2단계. 브랜치 준비

```bash
git checkout main
git checkout -b feature/T03-02-product-create
```
- 원격 동기화(pull)가 필요하면 사용자에게 먼저 알린다.
- 이전 task 브랜치가 머지되지 않은 상태라면, 그 브랜치에서 이어서 분기할지 사용자에게 확인한다.

## 3단계. 구현

- 계획에 적은 파일만 변경한다. 계획에 없던 파일이 필요해지면 **멈추고 다시 승인**을 받는다.
- 새로 만들기 전에 `.claude/guides/03-common-parts.md` 의 공통 부품(오류·페이징·정렬·LoginUser·Clock·api.js·dialog·CSS 클래스)을 쓴다. 같은 기능을 다시 만들지 않는다.
- 모든 클래스/메서드에 **한글 주석**(역할, 동작, 의도, 예외, 관련 기능 ID)을 단다.
- 반드시 지킬 구현 규칙
  - MyBatis는 `#{}` 만 사용 (`${}` 금지)
  - 컨트롤러 응답: 생성 201 + `Location`, 본문 없음 204, 오류는 `BusinessException(ErrorCode)` → ProblemDetail
  - 비밀 값은 `application-*.yml` 에 `${ENV_NAME}` 형태 참조만 둔다 (기본값으로 실제 비밀 값 금지)
  - 개인정보(연락처 등)는 목록/로그에서 마스킹
  - 로그에 비밀번호, 토큰, 개인정보 원문을 남기지 않는다
  - Thymeleaf 출력은 `th:text` (`th:utext` 금지)

### 레이어별 기본 형태 (참고)

```java
/**
 * 상품 REST API 컨트롤러.
 * - 관련 기능: F-PRD-01(상품 등록), F-PRD-02(상품 목록 조회)
 * - 화면이 아닌 JSON API만 담당하며, 비즈니스 규칙은 ProductService에 위임한다.
 */
@RestController
@RequestMapping("/api/v1/products")
public class ProductApiController {

    private final ProductService productService;

    // 생성자 주입: 테스트에서 Mock 주입이 쉽고, 불변 필드를 보장하기 위함
    public ProductApiController(ProductService productService) {
        this.productService = productService;
    }

    /**
     * 상품을 등록한다.
     * - 성공 시 201 Created 와 생성된 자원의 위치(Location 헤더)를 반환한다.
     * - 상품코드 중복 시 Service에서 409(PRODUCT_CODE_DUPLICATED) 예외가 발생한다.
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductCreateRequest request) {
        ProductResponse created = productService.create(request);
        URI location = URI.create("/api/v1/products/" + created.productId());
        return ResponseEntity.created(location).body(created);
    }
}
```

## 4단계. 테스트 작성

| 대상 | 방식 | 필수 시나리오 |
|---|---|---|
| Service | JUnit5 + Mockito | 정상, 업무 규칙 위반(409/400), 대상 없음(404) |
| Controller | `@WebMvcTest` + `spring-security-test` | 상태코드, Location, ProblemDetail 필드, 미인증 401, 권한 없음 403, 검증 실패 400 |
| Mapper | 승인된 DB 테스트 방식 | SQL 정상 동작, 조건 검색, 논리 삭제 제외 |

- `@DisplayName("상품코드가 중복되면 409를 반환한다")` 처럼 한글로 의도를 쓴다.
- **테스트를 삭제/비활성화/약화(assert 제거)해서 통과시키지 않는다.**

## 5단계. 빌드 확인 → 육안 확인 방법 안내 (서버는 사용자가 IntelliJ 에서 실행)

```bash
./gradlew clean build          # 테스트 포함 빌드 (Redis 가 실행 중이어야 함: brew services start redis)
./gradlew testRecord -PtaskId={TaskID} -Pchanged={이번 task 테스트 클래스,쉼표구분} -Pfailures={작업 중 실패 메모 파일} -Pnotes={추가검증 메모 파일}
                               # 테스트 실행 기록 HTML → docs/test-reports/{TaskID}.html (사용자 지시 2026-12-01)
```
- 빌드는 성공할 때까지 원인을 고친다. 해결이 어려우면 상황을 그대로 보고한다.
  - **예상과 다른 실패는 먼저 `.claude/guides/troubleshooting/` 을 검색**한다 (`grep -rn "핵심 단어" .claude/guides/troubleshooting/`). 처음 보는 원인이면 확인 후 그 분야 파일에 `TS-0XX` 항목을 추가하고 `troubleshooting/README.md` 목록에도 등록한다 (같은 커밋).
- **테스트 실행 기록 HTML 을 반드시 남긴다.** 마지막 `clean build` 결과를 `testRecord` 로 기록한다.
  - **`testRecord` 직전 실행은 반드시 전체 `clean build` 여야 한다.** "일부러 고장 내기" 같은 부분 실행(`--tests`) 뒤에는 원복 후 전체 빌드를 다시 돌린 다음 기록한다 (T01-04 에서 부분 실행 결과를 잘못 기록했다가 정정)
  - 긴 빌드는 맥이 잠들지 않게 `caffeinate -i ./gradlew clean build` 로 실행한다
  - `failures`: **작업 중(최종 실행 전) 의도하지 않게 실패한 테스트**와 원인·분류(코드 결함/테스트 데이터·작성 실수)·조치를 한 줄씩 적는다. 없었으면 "없음 — 첫 실행부터 통과" 라고 적는다 (2026-12-01 사용자 지시). 실패가 날 때마다 바로 메모해 두고 빠뜨리지 않는다
  - `notes`: 자동 테스트 외에 한 검증(일부러 고장 내기 결과, 미실시 항목)을 한 줄씩 적는다. `docs/test-reports/README.md` 목록에 추가하고 커밋에 포함한다.
- **AI 는 서버(`bootRun` 등)를 직접 띄우지 않는다.** (2026-12-01 사용자 지시) 동작 검증은 자동 테스트로 한다.
- 완료 보고에 사용자가 직접 확인할 방법을 적는다.
  1. IntelliJ 에서 `MiraeApplication` 실행 (local 프로파일 기본, 개발용 embedded PostgreSQL 자동 기동)
  2. 콘솔에서 확인할 로그 (예: `Started MiraeApplication`, `Redis 연결 확인 완료`)
  3. 접속 URL (`http://127.0.0.1:8080/...`), 확인할 화면/동작과 기대 결과
  4. 로그인 정보 — DB 계정으로 로그인 (`/login`). 개발 PC 는 초기 관리자 `admin` (비밀번호는 사용자가 정함, T01-07). 비밀번호를 대화에 쓰지 않는다
  5. 종료: IntelliJ Stop 한 번 (연타하면 개발 DB 프로세스가 남음)
- **prod 프로파일 기동, jar 운영 배포는 사용자의 명시적 지시가 있을 때만** 한다.

## 6단계. 작업 기록 및 로드맵 갱신

1. `docs/tasks/_TEMPLATE.md` 를 복사해 `docs/tasks/{TaskID}.md` 를 작성한다. (유지보수 이력 — 결정 이유·대안·테스트 증거)
2. `docs/07-roadmap.md` 의 해당 task 상태를 `완료` 로, 커밋 해시는 커밋 후 채운다.
3. 설계가 바뀌었다면 관련 메뉴 문서/DB/API 문서도 함께 갱신한다.
3-1. **지침 갱신** (`.claude/guides/README.md` 의 갱신 규칙): 새 공통 부품·패턴·패키지·가드 테스트·불변 규칙·레시피가 생겼으면 해당 지침 파일, 새 함정(원인 확인된 실패)이면 `troubleshooting/` 에 같은 커밋으로 반영한다. 지침이 코드와 다른 걸 발견하면 즉시 고친다.
4. **테이블을 새로 만들었으면 `docs/tables/{테이블명}.md` 에 테이블 명세서 + DDL 을 작성**하고 `docs/tables/README.md` 목록에 추가한다. 기존 테이블을 바꿨으면 해당 문서의 명세·DDL·변경 이력을 고친다. (양식: 개요 → 컬럼 명세 → 제약조건 → 인덱스 → 권한 → DDL → 변경 이력, 예시: `docs/tables/app_user.md`) — 누락·DDL 불일치는 `TableDocsCoverageTest` 가 빌드에서 잡는다

## 7단계. 커밋 (푸시는 지시가 있을 때만)

```bash
git add {변경 파일들을 명시적으로}   # git add -A 로 의도치 않은 파일(.env 등)이 들어가지 않게 주의
git commit -m "feat(product): 상품 등록/조회 API 구현 [T03-02]" -m "- 상품 등록 POST /api/v1/products (201 + Location)
- 상품코드 중복 시 409 ProblemDetail
- ProductService/Controller 테스트 추가"
```
- 커밋 전에 `git diff --cached` 로 비밀 값/불필요 파일이 없는지 확인한다.
- **`git push` 는 사용자가 "푸시해줘" 등 명시적으로 지시한 경우에만** 실행한다.

## 8단계. 완료 보고

```markdown
## [T03-02] 완료 보고

### 1. 변경한 파일과 이유
| 파일 | 이유 |
|---|---|

### 2. 실행한 빌드/테스트 명령과 결과
- `./gradlew clean build` → BUILD SUCCESSFUL (테스트 N개 통과)
- 테스트 실행 기록: `docs/test-reports/{TaskID}.html` (브라우저로 열어 확인)

### 3. 검토자가 특히 확인해야 할 부분
- ...

### 4. 확인하지 못했거나 남은 문제
- ...

### 5. 직접 확인 방법
- IntelliJ 에서 `MiraeApplication` 실행 → 콘솔에 `Started MiraeApplication` 확인
- 접속: http://127.0.0.1:8080/...
- 확인할 내용: (화면/동작과 기대 결과)
- 종료: IntelliJ Stop 한 번

### 다음 단계
- 커밋: `abc1234` (로컬) — **푸시할까요?**
- 다음 task 제안: T03-03 ...
```
