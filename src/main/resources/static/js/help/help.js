/*
 * 사용 설명서(도움말) 화면 스크립트 — T10-01 (설계: docs/menus/M10-help.md)
 *
 * - 찾기: 목차 위 검색 칸에 쓴 말로 절을 고른다 (글자 비교만 — 서버 요청 없음). 비우면 모두 보임
 *   ① 절 제목·찾기용 핵심어(data-keywords)에 그 말이 있는 절만 보인다 ("주제가 그것인 절")
 *   ② 본문에만 그 말이 지나가듯 나오는 절은 숨기고, 위쪽 "이 말이 나오는 다른 절" 에 링크로 보여 준다
 *   ③ ①에 맞는 절이 하나도 없으면 본문에 그 말이 나오는 절을 보여 준다 (핵심어에 없는 말도 찾게)
 *   — 처음 만든 찾기는 본문 글자만 비교해서 "재고조정" 에 정작 재고 관리 절이 빠지고 지나가듯 언급한 절만 남았다 (2026-12-11 사용자 제보)
 * - 인쇄: [인쇄 · PDF 저장] → 브라우저 인쇄 (찾기로 숨긴 절도 인쇄에는 모두 나온다 — app.css 인쇄 규칙)
 * - 목차 강조: 지금 화면에 보이는 절의 목차 항목에 is-current
 *
 * 보안: 화면 문구를 HTML 로 다루지 않는다 — 링크는 createElement + textContent 로 만든다 (innerHTML 금지, CSP).
 */
(function (window, document) {
    'use strict';

    const sections = Array.from(document.querySelectorAll('.help-section'));
    const tocLinks = Array.from(document.querySelectorAll('#help-toc a[href^="#"]'));
    // 목차 묶음 제목(시작하기·메뉴별·관리자·참고)과 바로 뒤 목록 — 찾기로 목록이 비면 제목도 숨긴다
    const tocGroups = Array.from(document.querySelectorAll('#help-toc .help-toc-group'))
        .map((label) => ({ label: label, list: label.nextElementSibling }))
        .filter((group) => group.list && group.list.classList.contains('help-toc-list'));
    const search = document.getElementById('help-search');
    const empty = document.getElementById('help-empty');
    const more = document.getElementById('help-more');
    const moreLinks = document.getElementById('help-more-links');

    /** 띄어쓰기·대소문자를 무시하고 비교한다 ("재고조정" 으로 "재고 조정" 도 찾게) */
    const normalize = (text) => (text || '').toLowerCase().replace(/\s+/g, '');

    /** 절 제목 — "화면 열기 →" 링크 글자는 빼고 (넣으면 "화면" 으로 찾을 때 모든 메뉴 절이 맞아 버린다) */
    function titleOf(section) {
        const heading = section.querySelector('.help-title');
        if (!heading) {
            return '';
        }
        return Array.from(heading.childNodes)
            .filter((node) => !(node.nodeType === 1 && node.classList.contains('help-open')))
            .map((node) => node.textContent)
            .join(' ')
            .replace(/\s+/g, ' ')
            .trim();
    }

    // 절마다 비교용 글자를 한 번만 만들어 둔다 (핵심어는 쉼표를 남겨 두어 "부족,안전" 처럼 핵심어 경계를 넘어 맞지 않게)
    const index = sections.map((section) => ({
        section: section,
        title: titleOf(section),
        topic: normalize(titleOf(section)) + ',' + normalize(section.getAttribute('data-keywords')),
        body: normalize(section.textContent)
    }));

    /** "다른 절" 링크를 다시 그린다 — 누르면 찾기를 지우고(모든 절 보임) 그 절로 이동한다 */
    function renderMore(items) {
        const links = items.map((item) => {
            const link = document.createElement('a');
            link.href = '#' + item.section.id;
            link.textContent = item.title;
            // 숨긴 절로는 이동할 수 없으므로 먼저 찾기를 지운다 (기본 동작인 # 이동은 이 처리 뒤에 일어난다)
            link.addEventListener('click', () => {
                search.value = '';
                filter();
            });
            return link;
        });
        moreLinks.replaceChildren(...links);
        more.hidden = links.length === 0;
    }

    /** 찾을 말에 맞는 절만 보이게 하고, 목차도 그 절만 남긴다. 보이는 절이 없으면 안내 문구 */
    function filter() {
        const query = normalize(search.value);
        let visible;
        let others = [];
        if (!query) {
            visible = index;
        } else {
            const topicMatches = index.filter((item) => item.topic.includes(query));
            const bodyMatches = index.filter((item) => !topicMatches.includes(item) && item.body.includes(query));
            if (topicMatches.length > 0) {
                visible = topicMatches;
                others = bodyMatches;
            } else {
                visible = bodyMatches;
            }
        }
        index.forEach((item) => {
            item.section.hidden = !visible.includes(item);
        });
        tocLinks.forEach((link) => {
            const target = document.getElementById(link.getAttribute('href').slice(1));
            link.parentElement.hidden = !!target && target.hidden;
        });
        tocGroups.forEach((group) => {
            group.label.hidden = Array.from(group.list.children).every((item) => item.hidden);
        });
        renderMore(others);
        empty.hidden = visible.length > 0;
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

    if (search && more && moreLinks) {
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
