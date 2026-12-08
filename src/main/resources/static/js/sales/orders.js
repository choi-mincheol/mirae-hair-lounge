/*
 * 판매 목록 화면 스크립트 — T06-04 (설계: docs/menus/M05-sales.md 2·3장, F-SAL-02)
 *
 * - 목록: GET /api/v1/sales-orders (검색어·기간·상태·거래처·정렬, 페이지) → 응답의 confirmedTotal·draftTotal 로 위쪽 합계
 * - 기간 기본값: 이번 달 1일 ~ 말일 (브라우저 날짜). 서버는 기간 1년 초과·시작일 > 종료일을 400 으로 막는다
 * - 주소에 ?customerId= 가 있으면 그 거래처만 — [전체 거래처 보기] 로 해제 (거래처 이름은 거래처 상세 API 로 표시)
 * - 줄을 누르거나 판매번호 링크로 상세 화면(/sales-orders/{id})에 간다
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

    // ===== 이벤트 연결 =====

    $('order-search').addEventListener('submit', (event) => {
        event.preventDefault();
        if (applySearchForm()) {
            load();
        }
    });
    $('search-reset').addEventListener('click', () => {
        $('order-search').reset();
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
    applySearchForm();
    renderCustomerFilter();
    load();
})(window, document);
