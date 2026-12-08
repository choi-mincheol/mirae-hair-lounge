/*
 * 재고 현황 화면 스크립트 — T05-04 (설계: docs/menus/M06-inventory.md 2·3장)
 *
 * - 현황: GET /api/v1/inventories (검색어·카테고리·안전재고 미달·정렬, 페이지) — 옵션 단위
 * - 입고: POST /api/v1/inventory-transactions {txnType: INBOUND} — 로그인 사용자 모두
 * - 조정: POST /api/v1/inventory-transactions {txnType: ADJUST_IN|ADJUST_OUT, reasonCode} — 관리자 (대화상자가 관리자에게만 그려진다)
 * - 재고 금액: GET /api/v1/inventory-valuations/current — 관리자 (표시 칸이 관리자에게만 그려진다)
 * - [이력]: 재고 이력 화면으로 이동 (?skuId=)
 * - 주소에 ?belowSafety=true 가 있으면 "안전재고 미달만" 을 켠 채로 시작 — 대시보드 "재고 부족" 카드에서 온 경우 (T07-02).
 *   [초기화] 하면 주소의 조건도 지운다
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지). 실제 권한 통제는 서버가 한다.
 */
(function (window, document) {
    'use strict';

    const { el, button, showError, clearError, formatNumber, intValue, emptyRow, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const UNIT_LABEL = { EA: '개', BOTTLE: '병', BOX: '박스', SET: '세트' };
    const COLUMN_COUNT = 7;
    const MAX_QUANTITY = 99999;
    const TXN_URL = '/api/v1/inventory-transactions';

    /** 관리자 화면인가 — 조정 대화상자는 관리자에게만 그려진다 (실제 권한은 서버가 검사) */
    const isAdmin = !!$('adjust-dialog');

    /** 검색 조건·페이지 */
    const state = { page: 0, size: 20, keyword: '', categoryId: '', sort: 'skuCode,asc', belowSafety: false };
    /** 입고·조정 대화상자 대상 옵션 (재고 현황 한 줄) */
    let target = null;

    // ===== 현황 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/inventories', {
                query: {
                    keyword: state.keyword, categoryId: state.categoryId, sort: state.sort,
                    belowSafety: state.belowSafety ? 'true' : '', page: state.page, size: state.size
                }
            });
            if (page.content.length === 0 && state.page > 0 && page.totalPages > 0) {
                state.page = page.totalPages - 1;
                return load();
            }
            renderRows(page);
            renderPagination(page);
        } catch (e) {
            $('inventory-rows').replaceChildren(emptyRow('목록을 불러오지 못했습니다.', COLUMN_COUNT));
        }
        loadValuation();
    }

    function renderRows(page) {
        const tbody = $('inventory-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow(state.belowSafety ? '안전재고 미달 옵션이 없습니다.' : '조건에 맞는 재고가 없습니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(stockRow));
    }

    function stockRow(stock) {
        const tr = el('tr', stock.belowSafety ? 'inventory-row is-short' : 'inventory-row');
        tr.appendChild(el('td', 'col-code', stock.skuCode));

        const nameCell = el('td', 'col-name');
        nameCell.appendChild(document.createTextNode(stock.productName));
        if (stock.optionName) {
            nameCell.appendChild(el('span', 'inventory-option', ' / ' + stock.optionName));
        }
        if (stock.skuStatus === 'STOPPED') {
            nameCell.appendChild(el('span', 'tag tag-muted', '판매중지'));
        }
        tr.appendChild(nameCell);

        tr.appendChild(el('td', null, UNIT_LABEL[stock.unit] || stock.unit));

        const qtyCell = el('td', 'col-num inventory-qty', formatNumber(stock.quantity));
        if (stock.belowSafety) {
            qtyCell.appendChild(el('span', 'tag tag-danger', '부족'));
        }
        tr.appendChild(qtyCell);
        tr.appendChild(el('td', 'col-num col-muted', formatNumber(stock.safetyStock)));
        tr.appendChild(el('td', 'col-muted', formatDate(stock.lastInboundAt)));

        const actions = el('td', 'col-actions');
        actions.appendChild(button('입고', 'btn-secondary', () => openInbound(stock)));
        if (isAdmin) {
            actions.appendChild(button('조정', 'btn-secondary', () => openAdjust(stock)));
        }
        actions.appendChild(button('이력', 'btn-ghost', () => {
            window.location.assign('/inventories/transactions?skuId=' + encodeURIComponent(stock.skuId));
        }));
        tr.appendChild(actions);
        return tr;
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('inventory-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}개 옵션`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    /** 재고 금액 (관리자에게만 칸이 있다) — 입고·조정 뒤에도 다시 읽는다 */
    async function loadValuation() {
        if (!$('valuation-total')) {
            return;
        }
        try {
            const v = await window.api.get('/api/v1/inventory-valuations/current', { silent: true });
            $('valuation-total').textContent = formatNumber(v.totalValue) + '원';
            $('valuation-count').textContent = `재고 있는 옵션 ${formatNumber(v.stockedSkuCount)}개`;
        } catch (e) {
            $('valuation-total').textContent = '-';
            $('valuation-count').textContent = '재고 금액을 불러오지 못했습니다.';
        }
    }

    /** "2026-12-03" (한국 시간 — 브라우저 시간대 기준), 없으면 "-" */
    function formatDate(value) {
        if (!value) {
            return '-';
        }
        const d = new Date(value);
        if (Number.isNaN(d.getTime())) {
            return value;
        }
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    async function loadCategories() {
        let categories = [];
        try {
            categories = await window.api.get('/api/v1/product-categories', { silent: true });
        } catch (e) {
            categories = [];
        }
        $('search-category').replaceChildren(new Option('전체', ''),
            ...categories.map((c) => new Option(c.active ? c.categoryName : `${c.categoryName} (미사용)`, String(c.categoryId))));
    }

    function applySearchForm() {
        state.keyword = $('search-keyword').value.trim();
        state.categoryId = $('search-category').value;
        state.sort = $('search-sort').value;
        state.belowSafety = $('search-below-safety').checked;
        state.page = 0;
    }

    function targetLabel(stock) {
        return `${stock.skuCode} ${stock.productName}` + (stock.optionName ? ` / ${stock.optionName}` : '');
    }

    /** 화면에서 먼저 거르는 수량 검사 (서버가 최종 검사) — 오류 문구 또는 null */
    function quantityProblem(value) {
        if (value === null) {
            return '수량을 입력해 주세요.';
        }
        if (Number.isNaN(value) || value < 1 || value > MAX_QUANTITY) {
            return '수량은 1 ~ 99,999 사이의 정수로 입력해 주세요.';
        }
        return null;
    }

    // ===== 입고 =====

    function openInbound(stock) {
        target = stock;
        $('inbound-form').reset();
        clearError($('inbound-error'));
        $('inbound-target').textContent = targetLabel(stock);
        $('inbound-current').textContent = `${formatNumber(stock.quantity)}${UNIT_LABEL[stock.unit] || ''}`;
        $('inbound-submit').disabled = false;
        $('inbound-dialog').showModal();
        $('inbound-quantity').focus();
    }

    async function submitInbound(event) {
        event.preventDefault();
        const box = $('inbound-error');
        clearError(box);
        const quantity = intValue($('inbound-quantity'));
        const problem = quantityProblem(quantity);
        if (problem) {
            showError(box, { detail: '입력값을 확인해 주세요.', errors: [{ reason: problem }] });
            $('inbound-quantity').focus();
            return;
        }
        $('inbound-submit').disabled = true;
        try {
            const result = await window.api.post(TXN_URL, {
                skuId: target.skuId, txnType: 'INBOUND', quantity,
                supplierName: $('inbound-supplier').value.trim(), memo: $('inbound-memo').value.trim()
            }, { silent: true });
            window.notify?.success(`${target.skuCode} ${formatNumber(quantity)}개 입고했습니다. 현재고 ${formatNumber(result.quantityAfter)}개`);
            $('inbound-dialog').close();
            load();
        } catch (e) {
            showError(box, e);
            $('inbound-submit').disabled = false;
        }
    }

    // ===== 조정 (관리자) =====

    function direction() {
        return document.querySelector('input[name="adjust-direction"]:checked').value;
    }

    function openAdjust(stock) {
        target = stock;
        $('adjust-form').reset();
        clearError($('adjust-error'));
        $('adjust-target').textContent = targetLabel(stock);
        $('adjust-current').textContent = `${formatNumber(stock.quantity)}${UNIT_LABEL[stock.unit] || ''}`;
        updatePreview();
        $('adjust-submit').disabled = false;
        $('adjust-dialog').showModal();
        $('adjust-quantity').focus();
    }

    /** "조정 후 재고: N개" 미리 보기 — 감소가 현재고보다 많으면 경고 (서버도 409 로 막는다) */
    function updatePreview() {
        const preview = $('adjust-preview');
        const quantity = intValue($('adjust-quantity'));
        if (!target || quantity === null || Number.isNaN(quantity) || quantity < 1) {
            preview.textContent = '';
            preview.classList.remove('is-warning');
            return;
        }
        const after = direction() === 'ADJUST_IN' ? target.quantity + quantity : target.quantity - quantity;
        preview.textContent = after < 0
            ? `현재고(${formatNumber(target.quantity)}개)보다 많이 줄일 수 없습니다.`
            : `조정 후 재고: ${formatNumber(after)}개`;
        preview.classList.toggle('is-warning', after < 0);
    }

    async function submitAdjust(event) {
        event.preventDefault();
        const box = $('adjust-error');
        clearError(box);
        const quantity = intValue($('adjust-quantity'));
        const reasons = [];
        const problem = quantityProblem(quantity);
        if (problem) {
            reasons.push({ reason: problem });
        }
        if (!$('adjust-reason').value) {
            reasons.push({ reason: '조정 사유를 선택해 주세요.' });
        }
        if (reasons.length) {
            showError(box, { detail: '입력값을 확인해 주세요.', errors: reasons });
            return;
        }
        const type = direction();
        if (type === 'ADJUST_OUT' && !window.confirm(`${target.skuCode} 재고를 ${formatNumber(quantity)}개 줄일까요?\n`
            + '재고 이력은 지울 수 없습니다. 잘못 줄였으면 [조정 증가]로 바로잡습니다.')) {
            return;
        }
        $('adjust-submit').disabled = true;
        try {
            const result = await window.api.post(TXN_URL, {
                skuId: target.skuId, txnType: type, quantity, reasonCode: $('adjust-reason').value, memo: $('adjust-memo').value.trim()
            }, { silent: true });
            window.notify?.success(`${target.skuCode} 재고를 조정했습니다. 현재고 ${formatNumber(result.quantityAfter)}개`);
            $('adjust-dialog').close();
            load();
        } catch (e) {
            showError(box, e); // 재고 부족 409 는 서버 문구에 현재고가 담겨 온다
            $('adjust-submit').disabled = false;
        }
    }

    // ===== 이벤트 연결 =====

    $('inventory-search').addEventListener('submit', (event) => {
        event.preventDefault();
        applySearchForm();
        load();
    });
    $('search-reset').addEventListener('click', () => {
        $('inventory-search').reset();
        window.history.replaceState(null, '', window.location.pathname); // 주소의 ?belowSafety= 도 지운다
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
    $('inbound-form').addEventListener('submit', submitInbound);
    $('inbound-dialog').addEventListener('close', () => { target = null; });
    if (isAdmin) {
        $('adjust-form').addEventListener('submit', submitAdjust);
        $('adjust-quantity').addEventListener('input', updatePreview);
        document.querySelectorAll('input[name="adjust-direction"]').forEach((r) => r.addEventListener('change', updatePreview));
        $('adjust-dialog').addEventListener('close', () => { target = null; });
    }
    bindDialogClose();

    // ===== 시작 =====

    // 대시보드 "재고 부족" 카드에서 왔으면 미달만 보기를 켠 채로 (같은 기준·같은 개수)
    if (new URLSearchParams(window.location.search).get('belowSafety') === 'true') {
        $('search-below-safety').checked = true;
        applySearchForm();
    }
    loadCategories();
    load();
})(window, document);
