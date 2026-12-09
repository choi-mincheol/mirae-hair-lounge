/*
 * 수금 내역 화면 스크립트 — T09-01b (설계: docs/menus/M08-receivable.md 2·5장, F-RCV-03·04)
 *
 * - 목록: GET /api/v1/receipts (검색어·기간·방법·거래처·정렬, 페이지) → 응답의 amountTotal 로 위쪽 합계
 * - 기간 기본값: 이번 달 1일 ~ 말일 (브라우저 날짜). 서버는 기간 1년 초과·시작일 > 종료일을 400 으로 막는다
 * - 주소에 ?customerId= 가 있으면 그 거래처만 — [전체 거래처 보기] 로 해제. 이때 기간은 비워 그 거래처의 전체 수금을 본다
 *   (미수금 화면의 [내역] 에서 들어오므로). 이름은 거래처 상세 API 로 표시
 * - 관리자: 줄마다 [삭제] — 확인 후 DELETE /api/v1/receipts/{id} (오입력 정정, 수정 기능은 없다). 실제 통제는 서버 권한 검사
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, button, formatNumber, emptyRow } = window.ui;
    const $ = (id) => document.getElementById(id);

    /** 수금 방법 → 표시 문구 (서버 ReceiptMethod) */
    const METHOD = { CASH: '현금', TRANSFER: '계좌이체', CARD: '카드', ETC: '기타' };
    const COLUMN_COUNT = 7;
    /** 관리자에게만 렌더링되는 표시 — 있으면 삭제 버튼을 그린다 */
    const isAdmin = Boolean($('receipt-admin-mode'));

    /** 주소의 거래처 ID (숫자만 받는다) */
    const params = new URLSearchParams(window.location.search);
    const customerParam = /^\d+$/.test(params.get('customerId') || '') ? params.get('customerId') : '';

    const state = { page: 0, size: 20, keyword: '', from: '', to: '', method: '', sort: 'receiptDate,desc', customerId: customerParam };

    // ===== 목록 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/receipts', {
                query: {
                    keyword: state.keyword, from: state.from, to: state.to, method: state.method, customerId: state.customerId,
                    sort: state.sort, page: state.page, size: state.size
                }
            });
            renderRows(page);
            renderPagination(page);
            $('total-amount').textContent = formatNumber(page.amountTotal) + ' 원';
        } catch (e) {
            // 기간 오류 등 서버 문구는 api.js 가 공통 알림으로 보여 준다
            $('receipt-rows').replaceChildren(emptyRow('수금 내역을 불러오지 못했습니다.', COLUMN_COUNT));
            $('total-amount').textContent = '-';
        }
    }

    function renderRows(page) {
        const tbody = $('receipt-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 수금이 없습니다. 기간을 넓혀 보세요. 수금 등록은 미수금 관리 화면에서 합니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(receiptRow));
    }

    function receiptRow(r) {
        const tr = el('tr', 'receipt-row');
        tr.appendChild(el('td', null, r.receiptDate));
        const customerCell = el('td', 'col-name', r.salonName);
        customerCell.appendChild(el('span', 'inventory-option', ' ' + r.customerCode));
        tr.appendChild(customerCell);
        tr.appendChild(el('td', 'col-num', formatNumber(r.amount)));
        tr.appendChild(el('td', null, METHOD[r.method] || r.method));
        tr.appendChild(el('td', 'receipt-memo', r.memo || ''));
        tr.appendChild(el('td', 'col-muted', r.createdByName || '-'));

        const actions = el('td', 'col-actions');
        if (isAdmin) {
            actions.appendChild(button('삭제', 'btn-danger', () => deleteReceipt(r)));
        }
        tr.appendChild(actions);
        return tr;
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('receipt-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}건`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    /** 거래처 하나만 볼 때 위에 표시 — 이름은 거래처 상세 API 에서 (실패하면 번호) */
    async function renderCustomerFilter() {
        $('customer-filter').hidden = !state.customerId;
        if (!state.customerId) {
            return;
        }
        $('customer-filter-label').textContent = `선택한 거래처(#${state.customerId})의 수금만 보는 중`;
        try {
            const c = await window.api.get('/api/v1/customers/' + state.customerId, { silent: true });
            $('customer-filter-label').textContent = `${c.salonName} (${c.customerCode}) 의 수금만 보는 중`;
        } catch (ignored) {
            // 삭제된 거래처 등 — 번호 표시를 그대로 둔다
        }
    }

    // ===== 삭제 (관리자) =====

    async function deleteReceipt(r) {
        const methodLabel = METHOD[r.method] || r.method;
        if (!window.confirm(`${r.salonName} 의 ${r.receiptDate} 수금 ${formatNumber(r.amount)}원(${methodLabel})을 삭제할까요?\n`
            + '잘못 넣은 수금을 지울 때만 쓰세요. 지우면 그만큼 미수금이 다시 늘어나고, 삭제 기록은 감사 로그에 남습니다.')) {
            return;
        }
        try {
            await window.api.delete('/api/v1/receipts/' + encodeURIComponent(r.receiptId));
            window.notify?.success('수금을 삭제했습니다.');
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다 (이미 삭제됨 404 등)
            load();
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
        state.method = $('search-method').value;
        state.sort = $('search-sort').value;
        state.page = 0;
        return true;
    }

    // ===== 이벤트 연결 =====

    $('receipt-search').addEventListener('submit', (event) => {
        event.preventDefault();
        if (applySearchForm()) {
            load();
        }
    });
    $('search-reset').addEventListener('click', () => {
        $('receipt-search').reset();
        setDefaultPeriod();
        applySearchForm();
        load();
    });
    $('customer-filter-clear').addEventListener('click', () => {
        state.customerId = '';
        window.history.replaceState(null, '', window.location.pathname); // 주소의 ?customerId= 도 지운다
        setDefaultPeriod();
        applySearchForm();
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

    // 거래처 하나만 볼 때는 기간을 비워 그 거래처의 전체 수금을 본다 (서버는 기간이 없으면 날짜 제한 없음)
    if (customerParam) {
        $('search-from').value = '';
        $('search-to').value = '';
    } else {
        setDefaultPeriod();
    }
    applySearchForm();
    renderCustomerFilter();
    load();
})(window, document);
