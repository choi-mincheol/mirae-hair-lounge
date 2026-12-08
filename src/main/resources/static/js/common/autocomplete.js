/*
 * 화면 공통 자동완성 (window.autocomplete) — T06-04 (설계: docs/menus/M05-sales.md 2장)
 *
 * 입력 칸 아래에 검색 결과 목록을 띄우고, 마우스나 키보드로 하나를 고르게 한다. 외부 라이브러리 없이 만든다
 * (CSP script-src 'self', 외부 CDN 금지). 판매 등록의 거래처·상품 검색이 처음 쓰고, 다른 화면도 이것을 쓴다.
 *
 * 사용 예
 *   const ac = window.autocomplete.attach({
 *       input: document.getElementById('customer-input'),
 *       list: document.getElementById('customer-options'),       // <ul role="listbox" hidden>
 *       search: async (term) => (await api.get('/api/v1/customers', { query: { keyword: term, status: 'ACTIVE' }, silent: true })).content,
 *       render: (c) => ({ label: c.salonName, meta: c.customerCode }),   // disabled: true 면 고를 수 없음, note: 흐린 안내
 *       onSelect: (c) => { ... }
 *   });
 *   ac.clear();   // 입력·목록 비우기
 *
 * 키보드: ↓/↑ 이동(고를 수 없는 항목은 건너뜀), Enter 선택(강조된 항목 — 처음엔 고를 수 있는 첫 항목), Esc 닫기.
 * 접근성: 입력 칸은 role=combobox, aria-expanded·aria-activedescendant 를 이 파일이 갱신한다.
 *
 * - 입력이 멈추고 250ms 뒤에 검색한다 (글자마다 서버를 부르지 않게). 늦게 도착한 이전 검색 결과는 버린다
 * - 검색 실패는 목록 안에 "검색하지 못했습니다" 로 보여 준다 (알림을 연달아 띄우지 않게 search 는 silent 호출 권장)
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지 — TemplateSecurityRulesTest 가 검사).
 */
(function (window, document) {
    'use strict';

    /** 입력이 멈춘 뒤 검색까지 기다리는 시간(ms) */
    const DELAY_MS = 250;
    /** 목록 항목 id 를 겹치지 않게 만들기 위한 일련번호 */
    let uid = 0;

    function attach(options) {
        const { input, list, search, render, onSelect, minLength = 1 } = options;
        const prefix = 'ac-' + (++uid) + '-';
        let items = [];        // 지금 목록의 데이터
        let views = [];        // render 결과 ({ label, meta, note, disabled })
        let active = -1;       // 강조된 항목 위치 (-1: 없음)
        let timer = null;
        let seq = 0;           // 검색 순번 — 늦게 온 이전 결과를 버리는 데 쓴다

        function open() {
            list.hidden = false;
            input.setAttribute('aria-expanded', 'true');
        }

        function close() {
            list.hidden = true;
            input.setAttribute('aria-expanded', 'false');
            input.removeAttribute('aria-activedescendant');
            active = -1;
        }

        /** 안내 한 줄 (검색 중·결과 없음·실패) — 고를 수 없다 */
        function showMessage(text) {
            items = [];
            views = [];
            const li = document.createElement('li');
            li.className = 'ac-message';
            li.textContent = text;
            list.replaceChildren(li);
            open();
        }

        function renderList() {
            if (items.length === 0) {
                showMessage('검색 결과가 없습니다.');
                return;
            }
            list.replaceChildren(...views.map((view, index) => {
                const li = document.createElement('li');
                li.id = prefix + index;
                li.className = 'ac-option' + (view.disabled ? ' is-disabled' : '');
                li.setAttribute('role', 'option');
                li.setAttribute('aria-selected', 'false');
                if (view.disabled) {
                    li.setAttribute('aria-disabled', 'true');
                }
                const label = document.createElement('span');
                label.className = 'ac-label';
                label.textContent = view.label;
                li.appendChild(label);
                [['ac-meta', view.meta], ['ac-note', view.note]].forEach(([cls, text]) => {
                    if (text) {
                        const span = document.createElement('span');
                        span.className = cls;
                        span.textContent = text;
                        li.appendChild(span);
                    }
                });
                // mousedown 에서 기본 동작을 막아야 입력 칸의 blur(목록 닫힘)보다 선택이 먼저 처리된다
                li.addEventListener('mousedown', (e) => e.preventDefault());
                li.addEventListener('click', () => choose(index));
                return li;
            }));
            open();
            setActive(firstEnabled(0, 1));
        }

        /** from 부터 step 방향으로 고를 수 있는 항목을 찾는다. 없으면 -1 */
        function firstEnabled(from, step) {
            for (let i = from; i >= 0 && i < views.length; i += step) {
                if (!views[i].disabled) {
                    return i;
                }
            }
            return -1;
        }

        function setActive(index) {
            active = index;
            Array.from(list.children).forEach((li, i) => {
                const on = i === index;
                li.classList.toggle('is-active', on);
                if (li.getAttribute('role') === 'option') {
                    li.setAttribute('aria-selected', on ? 'true' : 'false');
                }
                if (on) {
                    li.scrollIntoView({ block: 'nearest' });
                }
            });
            if (index >= 0) {
                input.setAttribute('aria-activedescendant', prefix + index);
            } else {
                input.removeAttribute('aria-activedescendant');
            }
        }

        function choose(index) {
            if (index < 0 || index >= items.length || views[index].disabled) {
                return;
            }
            const item = items[index];
            close();
            onSelect(item);
        }

        async function run(term) {
            const mySeq = ++seq;
            showMessage('검색 중…');
            let found;
            try {
                found = await search(term);
            } catch (e) {
                if (mySeq === seq) {
                    showMessage('검색하지 못했습니다. ' + (e && e.detail ? e.detail : '잠시 후 다시 시도해 주세요.'));
                }
                return;
            }
            if (mySeq !== seq) {
                return; // 그 사이 새 검색이 시작됨 — 이전 결과는 버린다
            }
            items = Array.isArray(found) ? found : [];
            views = items.map(render);
            renderList();
        }

        input.addEventListener('input', () => {
            window.clearTimeout(timer);
            const term = input.value.trim();
            if (term.length < minLength) {
                seq++;
                close();
                return;
            }
            timer = window.setTimeout(() => run(term), DELAY_MS);
        });

        input.addEventListener('keydown', (e) => {
            if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
                if (list.hidden || views.length === 0) {
                    return;
                }
                e.preventDefault();
                const step = e.key === 'ArrowDown' ? 1 : -1;
                const next = firstEnabled(active + step, step);
                if (next >= 0) {
                    setActive(next);
                }
            } else if (e.key === 'Enter') {
                // 목록이 열려 있으면 Enter 는 폼 제출이 아니라 선택이다
                if (!list.hidden) {
                    e.preventDefault();
                    choose(active);
                }
            } else if (e.key === 'Escape') {
                if (!list.hidden) {
                    e.preventDefault();
                    close();
                }
            }
        });

        input.addEventListener('blur', () => {
            window.clearTimeout(timer);
            seq++;
            close();
        });

        return Object.freeze({
            /** 입력 칸과 목록을 비운다 (선택 후 다음 검색을 위해) */
            clear() {
                window.clearTimeout(timer);
                seq++;
                input.value = '';
                close();
            },
            close
        });
    }

    window.autocomplete = Object.freeze({ attach });
})(window, document);
