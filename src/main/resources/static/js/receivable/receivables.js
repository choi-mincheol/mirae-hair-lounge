/*
 * 미수금 현황 화면 스크립트 — T09-01b (설계: docs/menus/M08-receivable.md 2·5장, F-RCV-01·02)
 *
 * - 현황: GET /api/v1/receivables (기준일·검색어·잔액 있는 거래처만·정렬, 페이지) → 응답의 합계 3개로 위쪽 요약
 * - 잔액이 양수면 "미수금", 음수면 "선수금"(미리 받은 돈, 부호 없이 금액만), 0 이면 "0" — 색과 함께 글자로도 구분한다
 * - 기준일 기본값: 오늘 (브라우저 날짜). 비우면 서버가 오늘(한국 날짜)로 계산한다
 * - 수금 등록: 줄의 [수금] (그 거래처로 고정, 금액 기본값 = 기준일 미수금) / [+ 수금 등록] (거래처 검색 — 거래중지 포함)
 *   → POST /api/v1/receipts. 수금일은 1년 전 ~ 오늘 (서버도 400 으로 막는다)
 * - [내역] → 수금 내역 화면(/receipts?customerId=)
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지). 메모에 금융정보를 적지 않도록 화면에 안내한다.
 */
(function (window, document) {
    'use strict';

    const { el, button, formatNumber, intValue, emptyRow, showError, clearError, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const COLUMN_COUNT = 6;
    /** 금액 상한 — 서버(ReceiptCreateRequest)와 같다 */
    const MAX_AMOUNT = 999999999999;

    const state = { page: 0, size: 20, asOf: '', keyword: '', onlyOutstanding: true, sort: 'outstanding,desc' };
    /** 수금 대화상자에서 고른 거래처 { customerId, label } */
    let dialogCustomer = null;

    // ===== 현황 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/receivables', {
                query: {
                    asOf: state.asOf, keyword: state.keyword, onlyOutstanding: state.onlyOutstanding,
                    sort: state.sort, page: state.page, size: state.size
                }
            });
            renderRows(page);
            renderPagination(page);
            $('total-sales').textContent = formatNumber(page.salesTotal) + ' 원';
            $('total-receipts').textContent = formatNumber(page.receiptTotal) + ' 원';
            $('total-outstanding').textContent = balanceText(page.outstandingTotal);
            $('summary-as-of').textContent = `${page.asOf} 기준 · 조회 조건 전체 · 확정 판매만 (부가세 포함)`;
        } catch (e) {
            // 서버 문구는 api.js 가 공통 알림으로 보여 준다
            $('receivable-rows').replaceChildren(emptyRow('미수금 현황을 불러오지 못했습니다.', COLUMN_COUNT));
            ['total-sales', 'total-receipts', 'total-outstanding'].forEach((id) => { $(id).textContent = '-'; });
        }
    }

    /** 잔액 → "미수금 12,000 원" / "선수금 3,000 원" / "0 원" */
    function balanceText(value) {
        const n = Number(value || 0);
        if (n > 0) {
            return `미수금 ${formatNumber(n)} 원`;
        }
        if (n < 0) {
            return `선수금 ${formatNumber(-n)} 원`;
        }
        return '0 원';
    }

    function renderRows(page) {
        const tbody = $('receivable-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow(state.onlyOutstanding
                ? '잔액(미수금·선수금)이 있는 거래처가 없습니다. [잔액 있는 거래처만] 을 끄면 전체를 봅니다.'
                : '판매나 수금 기록이 있는 거래처가 없습니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(receivableRow));
    }

    function receivableRow(r) {
        const outstanding = Number(r.outstanding);
        const tr = el('tr', 'receivable-row' + (r.status === 'INACTIVE' ? ' is-inactive' : ''));

        const nameCell = el('td', 'col-name', r.salonName);
        nameCell.appendChild(el('span', 'inventory-option', ' ' + r.customerCode));
        if (r.status === 'INACTIVE') {
            nameCell.appendChild(el('span', 'tag tag-muted receivable-tag', '거래중지'));
        }
        tr.appendChild(nameCell);
        tr.appendChild(el('td', 'col-num', formatNumber(r.salesTotal)));
        tr.appendChild(el('td', 'col-num', formatNumber(r.receiptTotal)));
        tr.appendChild(el('td', 'col-num receivable-balance' + (outstanding > 0 ? ' is-due' : outstanding < 0 ? ' is-prepaid' : ''),
            balanceText(outstanding)));
        tr.appendChild(el('td', null, r.lastReceiptDate || '없음'));

        const actions = el('td', 'col-actions');
        actions.appendChild(button('수금', 'btn-secondary', () => openDialog({
            customerId: r.customerId, label: `${r.salonName} (${r.customerCode})`, outstanding
        })));
        const history = el('a', 'btn btn-sm btn-ghost', '내역');
        history.href = '/receipts?customerId=' + encodeURIComponent(r.customerId);
        actions.appendChild(history);
        tr.appendChild(actions);
        return tr;
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('receivable-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}곳`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    // ===== 날짜 =====

    function toDateValue(d) {
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    function today() {
        return toDateValue(new Date());
    }

    /** 수금일 하한 = 오늘에서 1년 전 (서버 ReceiptCommandService 와 같은 규칙) */
    function oneYearAgo() {
        const d = new Date();
        d.setFullYear(d.getFullYear() - 1);
        return toDateValue(d);
    }

    function applySearchForm() {
        state.asOf = $('search-as-of').value;
        state.keyword = $('search-keyword').value.trim();
        state.onlyOutstanding = $('search-only-outstanding').checked;
        state.sort = $('search-sort').value;
        state.page = 0;
    }

    // ===== 수금 등록 대화상자 =====

    const customerAc = window.autocomplete.attach({
        input: $('receipt-customer-input'),
        list: $('receipt-customer-options'),
        // 거래중지 거래처도 수금을 받을 수 있으므로 상태 조건 없이 검색한다 (삭제된 거래처는 API 가 빼고 보냄)
        search: async (term) => (await window.api.get('/api/v1/customers', {
            query: { keyword: term, size: 10 }, silent: true
        })).content,
        render: (c) => ({ label: c.salonName, meta: c.customerCode, note: c.status === 'INACTIVE' ? '거래중지' : (c.region || '') }),
        onSelect: (c) => {
            setDialogCustomer({ customerId: c.customerId, label: `${c.salonName} (${c.customerCode})` });
            $('receipt-amount').focus();
        }
    });

    function setDialogCustomer(customer) {
        dialogCustomer = customer;
        $('receipt-customer-input').value = customer ? customer.label : '';
        $('receipt-customer-selected').textContent = customer
            ? '거래처: ' + customer.label
            : '거래중지 거래처도 수금을 받을 수 있습니다.';
    }

    // 고른 뒤 글자를 고치면 선택을 풀어, 보이는 이름과 실제로 보낼 거래처가 어긋나지 않게 한다
    $('receipt-customer-input').addEventListener('input', () => {
        if (dialogCustomer && $('receipt-customer-input').value !== dialogCustomer.label) {
            dialogCustomer = null;
            $('receipt-customer-selected').textContent = '거래처를 목록에서 골라 주세요.';
        }
    });

    /**
     * 대화상자를 연다. row 가 있으면(줄의 [수금]) 그 거래처로 고정하고, 미수금이 있으면 금액 기본값으로 넣는다.
     * 없으면([+ 수금 등록]) 거래처를 검색해 고른다.
     */
    function openDialog(row) {
        clearError($('receipt-error'));
        $('receipt-form').reset();
        customerAc.clear();
        $('receipt-date').value = today();
        $('receipt-date').min = oneYearAgo();
        $('receipt-date').max = today();
        $('receipt-customer-field').hidden = Boolean(row);
        setDialogCustomer(row ? { customerId: row.customerId, label: row.label } : null);
        if (row && row.outstanding > 0) {
            $('receipt-amount').value = String(row.outstanding);
        }
        $('receipt-submit').disabled = false;
        $('receipt-dialog').showModal();
        (row ? $('receipt-amount') : $('receipt-customer-input')).focus();
    }

    /** 입력 확인 → 오류 문구 목록 (비어 있으면 통과). 서버도 같은 규칙으로 400 을 돌려준다 */
    function validate(body) {
        const reasons = [];
        if (!body.customerId) {
            reasons.push('거래처를 목록에서 골라 주세요.');
        }
        if (!body.receiptDate) {
            reasons.push('수금일을 입력해 주세요.');
        } else if (body.receiptDate > today() || body.receiptDate < oneYearAgo()) {
            reasons.push('수금일은 1년 전부터 오늘까지만 입력할 수 있습니다.');
        }
        if (body.amount === null || Number.isNaN(body.amount) || body.amount < 1 || body.amount > MAX_AMOUNT) {
            reasons.push('금액은 1원 이상 999,999,999,999원 이하의 숫자로 입력해 주세요.');
        }
        return reasons;
    }

    async function submitForm(event) {
        event.preventDefault();
        const box = $('receipt-error');
        clearError(box);
        const body = {
            customerId: dialogCustomer ? dialogCustomer.customerId : null,
            receiptDate: $('receipt-date').value,
            amount: intValue({ value: $('receipt-amount').value.replaceAll(',', '') }),
            method: $('receipt-method').value,
            memo: $('receipt-memo').value.trim()
        };
        const reasons = validate(body);
        if (reasons.length) {
            showError(box, { detail: '입력값을 확인해 주세요.', errors: reasons.map((reason) => ({ reason })) });
            return;
        }

        $('receipt-submit').disabled = true;
        try {
            await window.api.post('/api/v1/receipts', body, { silent: true });
            window.notify?.success(`${dialogCustomer.label} 수금 ${formatNumber(body.amount)}원을 등록했습니다.`);
            $('receipt-dialog').close();
            load();
        } catch (e) {
            showError(box, e);
            $('receipt-submit').disabled = false;
        }
    }

    // ===== 이벤트 연결 =====

    $('receivable-search').addEventListener('submit', (event) => {
        event.preventDefault();
        applySearchForm();
        load();
    });
    $('search-reset').addEventListener('click', () => {
        $('receivable-search').reset();
        $('search-as-of').value = today();
        applySearchForm();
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
    $('receipt-create-open').addEventListener('click', () => openDialog(null));
    $('receipt-form').addEventListener('submit', submitForm);
    $('receipt-dialog').addEventListener('close', () => {
        $('receipt-form').reset();
        customerAc.clear();
        dialogCustomer = null;
    });
    bindDialogClose();

    // ===== 시작 =====

    $('search-as-of').value = today();
    applySearchForm();
    load();
})(window, document);
