/*
 * 판매 목록 화면 스크립트 — T06-04 (설계: docs/menus/M05-sales.md 2·3장, F-SAL-02)
 *
 * - 목록: GET /api/v1/sales-orders (검색어·기간·상태·거래처·정렬, 페이지) → 응답의 confirmedTotal·draftTotal 로 위쪽 합계
 * - 기간 기본값: 이번 달 1일 ~ 말일 (브라우저 날짜). 서버는 기간 1년 초과·시작일 > 종료일을 400 으로 막는다
 * - 주소에 ?customerId= 가 있으면 그 거래처만 — [전체 거래처 보기] 로 해제 (거래처 이름은 거래처 상세 API 로 표시)
 * - 주소에 ?status=DRAFT 등이 있으면 그 상태만, 기간은 비워 전체 날짜 — 대시보드 "미확정 판매" 카드(날짜 무관 건수)와 같은 목록 (T07-02).
 *   [초기화] 하면 주소의 ?status= 도 지운다
 * - 줄을 누르거나 판매번호 링크로 상세 화면(/sales-orders/{id})에 간다
 * - [CSV 다운로드] (T09-04): 지금 조회된 조건(state — 검색 칸만 바꾸고 [조회] 안 한 값은 쓰지 않음)으로
 *   POST /api/v1/sales-order-exports — 사유 대화상자는 common/download.js. 기간이 비어 있으면 서버가 400 (대화상자에 안내)
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, formatNumber, emptyRow } = window.ui;
    const $ = (id) => document.getElementById(id);

    /** 상태 → [표시 문구, 태그 색] */
    const STATUS = { DRAFT: ['임시 저장', 'tag-warning'], CONFIRMED: ['확정', 'tag-success'], CANCELED: ['취소', 'tag-muted'] };
    const COLUMN_COUNT = 7;

    /** 주소의 거래처 ID (숫자만 받는다) */
    const params = new URLSearchParams(window.location.search);
    const customerParam = /^\d+$/.test(params.get('customerId') || '') ? params.get('customerId') : '';
    /** 주소의 상태 (허용 값만 받는다 — 그 밖의 값은 무시) */
    const statusParam = Object.hasOwn(STATUS, params.get('status') || '') ? params.get('status') : '';

    const state = { page: 0, size: 20, keyword: '', from: '', to: '', status: '', sort: 'orderDate,desc', customerId: customerParam };

    // ===== 목록 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/sales-orders', {
                query: {
                    keyword: state.keyword, from: state.from, to: state.to, status: state.status, customerId: state.customerId,
                    sort: state.sort, page: state.page, size: state.size
                }
            });
            renderRows(page);
            renderPagination(page);
            $('total-confirmed').textContent = formatNumber(page.confirmedTotal) + ' 원';
            $('total-draft').textContent = formatNumber(page.draftTotal) + ' 원';
        } catch (e) {
            // 기간 오류 등 서버 문구는 api.js 가 공통 알림으로 보여 준다
            $('order-rows').replaceChildren(emptyRow('판매 목록을 불러오지 못했습니다.', COLUMN_COUNT));
            $('total-confirmed').textContent = '-';
            $('total-draft').textContent = '-';
        }
    }

    function renderRows(page) {
        const tbody = $('order-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 판매가 없습니다. 기간을 넓히거나 [판매 등록]으로 새로 만드세요.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(orderRow));
    }

    function orderRow(o) {
        const tr = el('tr', 'order-row' + (o.status === 'CANCELED' ? ' is-canceled' : ''));
        const href = '/sales-orders/' + o.orderId;

        const noCell = el('td', 'col-code');
        const link = el('a', null, o.orderNo);
        link.href = href;
        noCell.appendChild(link);
        tr.appendChild(noCell);

        tr.appendChild(el('td', null, o.orderDate));
        const customerCell = el('td', 'col-name', o.salonName);
        customerCell.appendChild(el('span', 'inventory-option', ' ' + o.customerCode));
        tr.appendChild(customerCell);
        tr.appendChild(el('td', 'col-num', formatNumber(o.itemCount)));
        tr.appendChild(el('td', 'col-num', formatNumber(o.totalAmount)));
        const statusCell = el('td');
        statusCell.appendChild(statusTag(o.status));
        tr.appendChild(statusCell);
        tr.appendChild(el('td', 'col-muted', o.createdByName || '-'));

        // 줄 어디를 눌러도 상세로 (링크를 직접 누른 경우는 링크가 처리)
        tr.addEventListener('click', (event) => {
            if (!event.target.closest('a')) {
                window.location.assign(href);
            }
        });
        return tr;
    }

    function statusTag(status) {
        const [label, cls] = STATUS[status] || [status, 'tag-muted'];
        return el('span', 'tag ' + cls, label);
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('order-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}건`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    /** 거래처 하나만 볼 때 위에 표시 — 이름은 거래처 상세 API 에서 (실패하면 번호) */
    async function renderCustomerFilter() {
        $('customer-filter').hidden = !state.customerId;
        if (!state.customerId) {
            return;
        }
        $('customer-filter-label').textContent = `선택한 거래처(#${state.customerId})의 판매만 보는 중`;
        try {
            const c = await window.api.get('/api/v1/customers/' + state.customerId, { silent: true });
            $('customer-filter-label').textContent = `${c.salonName} (${c.customerCode}) 의 판매만 보는 중`;
        } catch (ignored) {
            // 삭제된 거래처 등 — 번호 표시를 그대로 둔다
        }
    }

    // ===== 날짜 =====

    function toDateValue(d) {
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    /** 기간 기본값: 이번 달 1일 ~ 말일 */
    function setDefaultPeriod() {
        const today = new Date();
        $('search-from').value = toDateValue(new Date(today.getFullYear(), today.getMonth(), 1));
        $('search-to').value = toDateValue(new Date(today.getFullYear(), today.getMonth() + 1, 0));
    }

    /** 검색 칸 → 조건. 시작일이 종료일보다 늦으면 알리고 false (서버도 400 으로 막는다) */
    function applySearchForm() {
        const from = $('search-from').value;
        const to = $('search-to').value;
        if (from && to && from > to) {
            window.notify?.error('시작일은 종료일보다 늦을 수 없습니다.', '입력값 오류');
            return false;
        }
        state.keyword = $('search-keyword').value.trim();
        state.from = from;
        state.to = to;
        state.status = $('search-status').value;
        state.sort = $('search-sort').value;
        state.page = 0;
        return true;
    }

    /**
     * 주소의 ?status= 를 검색 칸에 반영한다. 기간은 비운다 — 대시보드의 미확정 건수는 날짜 무관 전체이므로
     * 같은 숫자가 보이게. 상태 조건이 없으면 아무것도 하지 않는다.
     */
    function applyStatusParam() {
        if (!statusParam) {
            return;
        }
        $('search-status').value = statusParam;
        $('search-from').value = '';
        $('search-to').value = '';
    }

    /** 주소에서 ?status= 만 지운다 (거래처 조건 ?customerId= 는 남김) */
    function removeStatusParam() {
        const next = new URLSearchParams(window.location.search);
        if (!next.has('status')) {
            return;
        }
        next.delete('status');
        const query = next.toString();
        window.history.replaceState(null, '', window.location.pathname + (query ? '?' + query : ''));
    }

    // ===== CSV 다운로드 (T09-04) =====

    /** 지금 조회된 조건 → 다운로드 요청 본문 (빈 값은 null) */
    function exportBody() {
        return {
            keyword: state.keyword || null,
            customerId: state.customerId ? Number(state.customerId) : null,
            status: state.status || null,
            from: state.from || null,
            to: state.to || null,
            sort: state.sort
        };
    }

    function openExport() {
        const period = state.from && state.to ? `판매일 ${state.from} ~ ${state.to}` : '판매일 기간이 비어 있습니다 — 기간을 넣고 [조회] 한 뒤 내려받으세요';
        window.exporter.open({
            title: '판매 목록 CSV 다운로드',
            description: `지금 조회된 조건으로 판매 1건을 1줄로 내려받습니다 (${period}, 최대 1년·2만 건). 메모는 포함하지 않습니다.`,
            url: '/api/v1/sales-order-exports',
            body: exportBody
        });
    }

    // ===== 이벤트 연결 =====

    $('order-export').addEventListener('click', openExport);

    $('order-search').addEventListener('submit', (event) => {
        event.preventDefault();
        if (applySearchForm()) {
            load();
        }
    });
    $('search-reset').addEventListener('click', () => {
        $('order-search').reset();
        removeStatusParam();
        setDefaultPeriod();
        applySearchForm();
        load();
    });
    $('customer-filter-clear').addEventListener('click', () => {
        state.customerId = '';
        state.page = 0;
        window.history.replaceState(null, '', window.location.pathname); // 주소의 ?customerId= 도 지운다
        renderCustomerFilter();
        load();
    });
    $('page-prev').addEventListener('click', () => {
        if (state.page > 0) {
            state.page -= 1;
            load();
        }
    });
    $('page-next').addEventListener('click', () => {
        state.page += 1;
        load();
    });

    // ===== 시작 =====

    setDefaultPeriod();
    applyStatusParam();
    applySearchForm();
    renderCustomerFilter();
    load();
})(window, document);
