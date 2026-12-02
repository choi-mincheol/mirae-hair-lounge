# 문제 해결 — 화면 · Thymeleaf · JS

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-050 Thymeleaf 주석이 브라우저 소스에 보인다 / 주석이 일찍 닫힌다
- **해결**: 내부 메모는 파서 주석 `<!--/* … */-->`. 본문에 `*/-->` 문자열을 쓰지 않는다
- **출처**: T00-03

### TS-051 인라인 스크립트·스타일·`onclick` 을 썼더니 빌드 실패
- **원인**: CSP(`script-src/style-src 'self'`) 규칙을 `TemplateSecurityRulesTest` 가 검사
- **해결**: 동작은 `static/js/{도메인}/*.js` 에서 `addEventListener`, 스타일은 `app.css` 클래스, DOM 은 `textContent`/`createElement`
- **출처**: T00-06

### TS-052 화면 컨트롤러에서 BusinessException 이 나면 500 페이지
- **원인**: 화면 요청의 미처리 예외는 컨테이너가 500 으로 처리 (`GlobalExceptionHandler` 는 API 용)
- **현황**: 화면은 골격만 그리고 데이터는 API 로 조회하는 구조라 영향 없음. 화면에서 업무 예외가 필요해지면 화면용 처리 추가
- **출처**: T00-03
