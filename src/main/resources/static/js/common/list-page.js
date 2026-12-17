/*
 * 목록 화면 공통 동작 (window.listPage) — T10-02 (계획: docs/11-common-parts-plan.md 3장)
 *
 * 목록 화면 10개에 복사돼 있던 쪽 넘기기·조회·초기화 동작을 한 곳에 모았다. 고치면 모든 목록 화면에 같이 반영된다.
 * 마크업은 templates/fragments/list.html :: pagination (id 고정: page-prev · page-info · page-next).
 *
 * 사용법 (화면 JS):
 *   const list = window.listPage.attach({
 *       form: $('customer-search'),   // 검색 줄 <form> — 제출(Enter·[조회])하면 첫 쪽부터 조회
 *       state,                        // 화면 상태 객체 — state.page 를 이 부품이 바꾼다 (조회·초기화 → 0, 이전/다음 → ±1)
 *       unit: '곳',                   // 쪽 안내의 총 건수 단위 "총 N곳"
 *       readForm: applySearchForm,    // 검색 칸 → state. false 를 돌려주면 조회하지 않는다 (기간 오류 등 — 문구는 화면이 표시)
 *       resetForm: () => { ... },     // (선택) [초기화] 때 form.reset() 뒤에 화면별 기본값 (기본 기간·주소 조건 지우기 등)
 *       load,                         // 지금 state 로 목록을 불러오는 함수 ([이전]/[다음])
 *       search: loadAll               // (선택) [조회]·[초기화] 때 부를 함수 — 없으면 load (접속기록: 목록 + 반복 실패 카드)
 *   });
 *
 *   async function load() {
 *       try {
 *           // list.fetch: 요청 → (마지막 쪽이 비었으면 앞 쪽으로 다시 요청) → 쪽 안내·[이전]/[다음] 표시 → 응답
 *           const page = await list.fetch(() => window.api.get(url, { query: { ..., page: state.page, size: state.size } }));
 *           renderRows(page);
 *       } catch (e) { ... }
 *   }
 *
 *   다른 버튼에서 "검색 칸 읽기 → 첫 쪽 → 조회" 가 필요하면 list.search() (예: 사용자 화면 [장기 미접속 보기]).
 *
 * 화면에 남기는 것: 검색 칸 읽기·화면별 기본값·불러오기·표 그리기, 주소(?customerId= 등) 조건 처리.
 * 보안: 문구는 textContent 로만 넣는다 (innerHTML 금지 — TemplateSecurityRulesTest).
 */
(function (window, document) {
    'use strict';

    function byId(id) {
        return document.getElementById(id);
    }

    /**
     * 쪽 안내 "현재 / 전체 페이지 · 총 N단위" 와 [이전]/[다음] 사용 가능 여부를 표시한다.
     * 결과가 0건이면 전체 쪽 수가 0 이라 "0 / 0 페이지", 두 버튼 모두 비활성.
     */
    function renderPagination(page, unit) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        byId('page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}${unit}`;
        byId('page-prev').disabled = page.page <= 0;
        byId('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    /**
     * 목록 화면에 쪽 넘기기·조회·초기화를 연결하고, 화면 load 에서 쓸 도구(fetch·search)를 돌려준다.
     *
     * @param {object} options 위 파일 머리 주석의 사용법 참고 (form·state·unit·readForm·load 필수)
     * @returns {{fetch: function(function(): Promise<object>): Promise<object>, search: function(): void}}
     */
    function attach(options) {
        const { form, state, unit, readForm, resetForm, load } = options;
        const search = options.search || load;
        if (!form || !state || !unit || typeof readForm !== 'function' || typeof load !== 'function') {
            // 화면 연결 실수는 개발 중에 바로 드러나게 한다 (조용히 동작하지 않는 버튼 방지)
            throw new Error('listPage.attach: form·state·unit·readForm·load 를 모두 넘겨야 합니다.');
        }

        /** 검색 칸을 읽어 첫 쪽부터 조회한다. 검색 칸이 잘못됐으면(readForm 이 false) 조회하지 않는다 */
        function searchFromFirstPage() {
            if (readForm() === false) {
                return;
            }
            state.page = 0;
            search();
        }

        /**
         * 한 쪽을 요청한다. 마지막 쪽의 항목을 지우거나 상태를 바꿔 지금 쪽이 비었으면(뒤에 쪽이 더 없음)
         * 남은 마지막 쪽으로 옮겨 한 번 더 요청한다 — "3 / 2 페이지" 와 빈 표가 보이지 않게.
         * 요청이 실패하면 예외를 그대로 던진다 (오류 표시는 화면의 catch 가 한다).
         */
        async function fetchPage(request) {
            let page = await request();
            if (page.content.length === 0 && state.page > 0 && page.totalPages > 0) {
                state.page = page.totalPages - 1;
                page = await request();
            }
            renderPagination(page, unit);
            return page;
        }

        form.addEventListener('submit', (event) => {
            event.preventDefault();
            searchFromFirstPage();
        });
        // [초기화]: 검색 칸을 처음 값으로 → 화면별 기본값 → 첫 쪽부터 조회
        byId('search-reset').addEventListener('click', () => {
            form.reset();
            if (resetForm) {
                resetForm();
            }
            searchFromFirstPage();
        });
        // [이전]/[다음]: 검색 조건은 그대로 두고 쪽만 옮긴다 (검색 칸을 다시 읽지 않음 — 조회한 조건 기준)
        byId('page-prev').addEventListener('click', () => {
            if (state.page > 0) {
                state.page -= 1;
                load();
            }
        });
        byId('page-next').addEventListener('click', () => {
            state.page += 1;
            load();
        });

        return { fetch: fetchPage, search: searchFromFirstPage };
    }

    window.listPage = { attach };
})(window, document);
