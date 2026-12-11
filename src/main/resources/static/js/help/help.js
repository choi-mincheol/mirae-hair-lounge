/*
 * 사용 설명서(도움말) 화면 스크립트 — T10-01 (설계: docs/menus/M10-help.md)
 *
 * - 찾기: 목차 위 검색 칸에 쓴 말이 들어간 절만 보여 준다 (글자 비교만 — 서버 요청 없음). 비우면 모두 보임
 * - 인쇄: [인쇄 · PDF 저장] → 브라우저 인쇄 (찾기로 숨긴 절도 인쇄에는 모두 나온다 — app.css 인쇄 규칙)
 * - 목차 강조: 지금 화면에 보이는 절의 목차 항목에 is-current
 *
 * 보안: 문구는 다루지 않고 hidden·class 만 바꾼다 (innerHTML 금지, CSP).
 */
(function (window, document) {
    'use strict';

    const sections = Array.from(document.querySelectorAll('.help-section'));
    const tocLinks = Array.from(document.querySelectorAll('#help-toc a[href^="#"]'));
    const search = document.getElementById('help-search');
    const empty = document.getElementById('help-empty');

    /** 띄어쓰기·대소문자를 무시하고 비교한다 ("재고조정" 으로 "재고 조정" 도 찾게) */
    const normalize = (text) => (text || '').toLowerCase().replace(/\s+/g, '');

    /** 찾을 말이 들어간 절만 보이게 하고, 목차도 그 절만 남긴다. 보이는 절이 없으면 안내 문구 */
    function filter() {
        const query = normalize(search.value);
        let shown = 0;
        sections.forEach((section) => {
            const match = !query || normalize(section.textContent).includes(query);
            section.hidden = !match;
            if (match) {
                shown++;
            }
        });
        tocLinks.forEach((link) => {
            const target = document.getElementById(link.getAttribute('href').slice(1));
            link.parentElement.hidden = !!target && target.hidden;
        });
        empty.hidden = shown > 0;
    }

    /** 화면 위쪽에 걸친 절의 목차 항목을 강조 (IntersectionObserver 가 없는 브라우저는 강조 없이) */
    function watchCurrent() {
        if (!('IntersectionObserver' in window)) {
            return;
        }
        const observer = new window.IntersectionObserver((entries) => {
            entries.filter((e) => e.isIntersecting).forEach((e) => {
                tocLinks.forEach((link) => link.classList.toggle('is-current', link.getAttribute('href') === '#' + e.target.id));
            });
        }, { rootMargin: '-80px 0px -70% 0px' });
        sections.forEach((section) => observer.observe(section));
    }

    if (search) {
        search.addEventListener('input', filter);
        // Esc 로 찾기 지우기
        search.addEventListener('keydown', (event) => {
            if (event.key === 'Escape') {
                search.value = '';
                filter();
            }
        });
    }
    const print = document.getElementById('help-print');
    if (print) {
        print.addEventListener('click', () => window.print());
    }
    watchCurrent();
})(window, document);
