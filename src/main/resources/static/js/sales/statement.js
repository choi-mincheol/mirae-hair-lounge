/*
 * 거래명세서 인쇄 화면 스크립트 — T06-05 (설계: docs/menus/M05-sales.md F-SAL-06)
 *
 * 내용은 서버가 모두 그려 두었다. 여기서는 두 가지만 한다.
 * - [인쇄]: 브라우저 인쇄 창 (PDF 로 저장도 여기서 — 대상 프린터를 "PDF 로 저장")
 * - "공급자 보관용도 함께 인쇄": 둘째 장(data-copy="supplier")의 hidden 을 끄고 켠다 — 인쇄 CSS 가 장마다 새 쪽으로 넘긴다
 *
 * 보안: 인라인 스크립트 대신 이 파일에서 addEventListener 로 연결한다 (CSP script-src 'self').
 */
(function (window, document) {
    'use strict';

    const printButton = document.getElementById('btn-print');
    const copyToggle = document.getElementById('copy-supplier');
    if (!printButton) {
        return; // 인쇄할 수 없는 판매(임시 저장·취소) — 안내만 있는 화면
    }

    copyToggle.addEventListener('change', () => {
        document.querySelectorAll('[data-copy="supplier"]').forEach((sheet) => {
            sheet.hidden = !copyToggle.checked;
        });
    });
    printButton.addEventListener('click', () => window.print());
})(window, document);
