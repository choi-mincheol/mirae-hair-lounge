# 테스트 실행 기록 (HTML)

> - task 마다 **실제로 실행한 테스트 결과**(JUnit XML)를 사람이 읽는 HTML 한 파일로 남긴다. (2026-12-01 사용자 지시)
> - 파일을 브라우저로 열면 전체·통과·실패 수, 테스트 클래스별 결과, 각 테스트가 무엇을 확인하는지(테스트 이름), 실행 일시·커밋, **작업 중 실패와 조치(최종 실행 전 중간 실패 이력)**, 자동 테스트 외 추가 검증(일부러 고장 내기 등)을 볼 수 있다.
> - 생성: `./gradlew clean build` 후 `./gradlew testRecord -PtaskId={TaskID} -Pchanged=... -Pfailures=... -Pnotes=...` (도구: `gradle/test-record.gradle`)
> - 이 파일들은 기록용이다. 최신 결과를 직접 보려면 `./gradlew clean build` 후 `build/reports/tests/test/index.html` 을 연다.

| Task | 기록 | 결과 | 비고 |
|---|---|---|---|
| T01-03 | [T01-03.html](T01-03.html) | 206 / 206 통과 | 로그인 API — 기록 도구 도입 전 실행 결과를 main 병합 후 기록. 작업 중 실패: 없음 (칸은 나중에 직접 추가) |
| T01-07 | [T01-07.html](T01-07.html) | 220 / 220 통과 | 초기 관리자 부트스트랩. 작업 중 실패: 테스트 데이터 실수 3건 (원인·조치 기록) |
| T01-07 보완 | [T01-07-encoding.html](T01-07-encoding.html) | 222 / 222 통과 | mirae.env 한글 값 깨짐 수정 (`[encoding=utf-8]`) |
| T01-04 | [T01-04.html](T01-04.html) | 251 / 251 통과 | JWT 인증 필터·SecurityConfig·로그인 화면. 작업 중 실패: 인증 방식 변경 영향 18건 + 기대값·도구 문제 3건 |
| T01-05 | [T01-05.html](T01-05.html) | 277 / 277 통과 | 토큰 재발급·재사용 탐지·로그아웃·동시 세션. 작업 중 실패: 없음 |
