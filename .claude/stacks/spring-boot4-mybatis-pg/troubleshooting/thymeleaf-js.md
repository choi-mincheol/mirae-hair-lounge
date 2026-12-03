# 스택 함정 — Thymeleaf · Vanilla JS · CSP

> 스택 공통 지식 (프로젝트 무관). 형식: [README.md](README.md)

### S-050 Thymeleaf 주석이 브라우저 소스에 보인다 / 주석이 일찍 닫힌다
- **해결**: 내부 메모는 파서 주석 `<!--/* … */-->`. 본문에 `*/-->` 문자열을 쓰지 않는다

### S-051 CSP 를 걸었더니 화면 동작이 막힌다
- **원인**: `script-src/style-src 'self'` 는 인라인 `<script>`·`<style>`·`style=""`·`onclick` 을 차단
- **해결**: 동작은 정적 JS 파일에서 `addEventListener`, 스타일은 CSS 클래스, DOM 은 `textContent`/`createElement` (`innerHTML` 금지). 규칙은 정규식 정적 검사 테스트로 빌드에서 강제 — 검사 전에 주석을 제거하고, 검사기 자체도 위반을 잡는지 테스트

### S-052 화면 컨트롤러에서 업무 예외가 나면 500 페이지
- **원인**: `@RestControllerAdvice` 계열 처리기는 API 용 — 화면 요청의 미처리 예외는 컨테이너가 500 으로
- **해결**: 화면은 골격만 그리고 데이터는 API 로 조회하는 구조로 피하거나, 화면용 예외 처리를 따로 둔다

### S-053 모달 UI 를 라이브러리 없이 (CSP 준수)
- **해결**: 브라우저 기본 `<dialog>` + `showModal()` / `close()`. 닫기는 `close` 이벤트로 일괄 처리 (일회성 비밀 값은 이때 지운다)
