/*
 * 판매 등록·수정 화면 스크립트 — T06-04 (설계: docs/menus/M05-sales.md 2장, F-SAL-01·03)
 *
 * - 등록: POST /api/v1/sales-orders → 201 + 상세 응답 / 수정: PUT /api/v1/sales-orders/{id} (임시 저장 건만)
 * - [저장 후 확정]: 저장한 뒤 PATCH /api/v1/sales-orders/{id} {status:"CONFIRMED"}.
 *   확정이 실패해도(재고 부족·판매중지 옵션 등) 임시 저장은 남는다 → 상세 화면으로 가서 문제 품목을 보여 준다 (사용자 결정)
 * - 거래처 자동완성: GET /api/v1/customers?status=ACTIVE (거래중만)
 * - 상품 자동완성: GET /api/v1/inventories?keyword= (옵션 단위 — 현재고·판매가·판매 상태가 한 번에 온다). 판매중지 옵션은 고를 수 없다
 * - 키보드만으로 입력: 상품 검색 → Enter(선택) → 수량 칸 → Enter → 다시 상품 검색 칸
 * - 같은 옵션은 한 줄만 (이미 있으면 그 줄의 수량 칸으로 이동). 단가를 비우면 서버가 현재 판매가로 계산한다
 * - 지난번 판매 단가 (T09-07): 거래처를 고르거나 줄을 추가하면 GET /api/v1/customers/{id}/last-sale-prices?skuIds=… 로
 *   그 거래처에 그 옵션을 마지막으로 판 단가(확정 판매)를 받아 단가 칸 아래에 "지난번 8,000원 (11/01)" 로 보여 준다.
 *   누르면 단가 칸에 그 값을 넣는다 (자동으로 넣지 않음 — 지난번에 잘못 넣은 값이 따라가지 않게). 거래처를 바꾸면 다시 받는다
 * - 화면의 금액·합계·재고 부족 표시는 참고용 — 요청에는 옵션·수량·단가만 보내고 금액은 서버가 계산한다.
 *   실제 재고 차단은 확정 때 서버가 한다 (409)
 * - 상세 화면에 결과를 넘길 때는 sessionStorage('mirae.sales.flash')에 판매 ID·안내 문구·오류만 잠깐 담는다 (개인정보 없음)
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, button, formatNumber, intValue } = window.ui;
    const $ = (id) => document.getElementById(id);

    const FLASH_KEY = 'mirae.sales.flash';
    const MAX_ITEMS = 100;
    const MAX_QUANTITY = 99999;
    const MAX_PRICE = 100000000;

    /** 수정이면 판매 ID (등록이면 빈 문자열) */
    const orderId = $('order-form-page').dataset.orderId || '';

    const state = {
        customer: null,   // { customerId, label }
        items: [],        // { skuId, skuCode, productName, optionName, stock(숫자|null), salePrice, quantity, unitPrice('' = 판매가),
                          //   lastPrice({ unitPrice, orderDate, orderNo } | null — 이 거래처에 마지막으로 판 단가) }
        saving: false,
        locked: false
    };

    // ===== 거래처 =====

    window.autocomplete.attach({
        input: $('customer-input'),
        list: $('customer-options'),
        search: async (term) => (await window.api.get('/api/v1/customers', {
            query: { keyword: term, status: 'ACTIVE', size: 10 }, silent: true
        })).content,
        render: (c) => ({ label: c.salonName, meta: c.customerCode, note: c.region || '' }),
        onSelect: (c) => {
            setCustomer({ customerId: c.customerId, label: `${c.salonName} (${c.customerCode})` });
            $('order-date').focus();
        }
    });

    function setCustomer(customer) {
        state.customer = customer;
        $('customer-input').value = customer ? customer.label : '';
        $('customer-selected').textContent = customer ? '선택됨: ' + customer.label : '거래중인 거래처만 검색됩니다.';
        loadLastPrices();
    }

    // ===== 지난번 판매 단가 (T09-07) =====

    /**
     * 고른 거래처에 품목 옵션들을 마지막으로 판 단가를 받아 둔다 (skuIds 를 주면 그 옵션만 — 줄 추가 때).
     * 참고용 표시라 실패해도 조용히 넘어간다. 거래처가 없으면 표시를 지운다.
     */
    async function loadLastPrices(skuIds) {
        const customer = state.customer;
        const ids = skuIds || state.items.map((item) => item.skuId);
        if (!customer) {
            state.items.forEach((item) => { item.lastPrice = null; });
            refreshLastPrices();
            return;
        }
        if (ids.length === 0) {
            return;
        }
        let rows;
        try {
            rows = await window.api.get(`/api/v1/customers/${encodeURIComponent(customer.customerId)}/last-sale-prices`, {
                query: { skuIds: ids }, silent: true
            });
        } catch (ignored) {
            return;
        }
        if (state.customer !== customer) {
            return; // 그 사이 거래처가 바뀌었다 — 새 거래처 기준으로 다시 받는 중이라 늦게 온 응답은 버린다
        }
        const found = new Map(rows.map((row) => [row.skuId, row]));
        state.items.forEach((item) => {
            if (ids.includes(item.skuId)) {
                item.lastPrice = found.get(item.skuId) || null;
            }
        });
        refreshLastPrices();
    }

    /** 줄마다 "지난번" 표시만 고친다 (줄을 다시 그리지 않아 입력 중인 칸의 커서가 유지된다) */
    function refreshLastPrices() {
        const rows = $('item-rows').children;
        state.items.forEach((item, index) => {
            if (rows[index]) {
                applyLastPrice(rows[index], item);
            }
        });
    }

    function applyLastPrice(tr, item) {
        const hint = tr.querySelector('.item-last-price');
        const last = item.lastPrice;
        hint.hidden = !last;
        hint.textContent = last ? `지난번 ${formatNumber(last.unitPrice)}원 (${shortDate(last.orderDate)})` : '';
        hint.title = last ? `판매 ${last.orderNo} · ${last.orderDate} — 누르면 단가 칸에 넣습니다` : '';
    }

    /** 판매일 "2026-11-01" → 올해면 "11/01", 아니면 "2025-11-01" */
    function shortDate(date) {
        return String(date).startsWith(today().slice(0, 5)) ? String(date).slice(5).replace('-', '/') : String(date);
    }

    // 거래처를 고른 뒤 글자를 고치면 선택을 풀어, 화면에 보이는 이름과 실제로 보낼 거래처가 어긋나지 않게 한다
    $('customer-input').addEventListener('input', () => {
        if (state.customer && $('customer-input').value !== state.customer.label) {
            state.customer = null;
            $('customer-selected').textContent = '거래처를 목록에서 골라 주세요.';
            loadLastPrices(); // 지난번 표시를 지운다 (다른 거래처의 단가가 남지 않게)
        }
    });

    // ===== 품목 =====

    const skuAc = window.autocomplete.attach({
        input: $('sku-input'),
        list: $('sku-options'),
        search: async (term) => (await window.api.get('/api/v1/inventories', {
            query: { keyword: term, size: 15 }, silent: true
        })).content,
        render: (s) => ({
            label: skuName(s),
            meta: `${s.skuCode} · 현재고 ${formatNumber(s.quantity)} · ${formatNumber(s.salePrice)}원`,
            note: s.skuStatus === 'ON_SALE' ? '' : '판매중지 — 고를 수 없음',
            disabled: s.skuStatus !== 'ON_SALE'
        }),
        onSelect: addItem
    });

    function skuName(s) {
        return s.optionName ? `${s.productName} / ${s.optionName}` : s.productName;
    }

    /** 자동완성에서 고른 옵션을 줄로 추가한다. 이미 있는 옵션이면 그 줄의 수량 칸으로 간다 */
    function addItem(s) {
        skuAc.clear();
        const index = state.items.findIndex((item) => item.skuId === s.skuId);
        if (index >= 0) {
            window.notify?.info('이미 추가한 옵션입니다. 수량을 고쳐 주세요.');
            focusQuantity(index);
            return;
        }
        if (state.items.length >= MAX_ITEMS) {
            window.notify?.error(`품목은 ${MAX_ITEMS}줄까지 입력할 수 있습니다.`, '입력값 오류');
            return;
        }
        state.items.push({
            skuId: s.skuId, skuCode: s.skuCode, productName: s.productName, optionName: s.optionName,
            stock: s.quantity, salePrice: s.salePrice, quantity: 1, unitPrice: '', lastPrice: null
        });
        renderItems();
        focusQuantity(state.items.length - 1);
        if (state.customer) {
            loadLastPrices([s.skuId]);
        }
    }

    function focusQuantity(index) {
        const input = $('item-rows').querySelectorAll('.item-qty')[index];
        if (input) {
            input.focus();
            input.select();
        }
    }

    function renderItems() {
        $('item-rows').replaceChildren(...state.items.map(itemRow));
        renderTotal();
    }

    function itemRow(item, index) {
        const tr = el('tr', 'order-item-row');
        tr.appendChild(el('td', 'col-no', String(index + 1)));

        const nameCell = el('td', 'col-name', skuName(item));
        nameCell.appendChild(el('span', 'inventory-option', ' ' + item.skuCode));
        const warn = el('span', 'tag tag-danger item-stock-warn', '재고 부족');
        warn.hidden = true;
        nameCell.appendChild(warn);
        tr.appendChild(nameCell);

        tr.appendChild(el('td', 'col-num', item.stock === null ? '-' : formatNumber(item.stock)));

        const qtyCell = el('td', 'col-num');
        const qty = numberInput('item-qty', `${index + 1}번째 줄 수량`, 1, MAX_QUANTITY);
        qty.value = String(item.quantity);
        qtyCell.appendChild(qty);
        tr.appendChild(qtyCell);

        const priceCell = el('td', 'col-num');
        const price = numberInput('item-price', `${index + 1}번째 줄 단가 (비우면 판매가)`, 0, MAX_PRICE);
        price.value = item.unitPrice;
        price.placeholder = item.salePrice === null || item.salePrice === undefined ? '판매가' : String(item.salePrice);
        priceCell.appendChild(price);
        // 지난번 판매 단가 — 누르면 단가 칸에 넣는다 (T09-07)
        const lastHint = el('button', 'item-last-price');
        lastHint.type = 'button';
        lastHint.hidden = true;
        lastHint.addEventListener('click', () => {
            if (item.lastPrice) {
                price.value = String(Number(item.lastPrice.unitPrice));
                price.dispatchEvent(new Event('input'));
                price.focus();
            }
        });
        priceCell.appendChild(lastHint);
        tr.appendChild(priceCell);

        const amountCell = el('td', 'col-num item-amount');
        tr.appendChild(amountCell);

        const actionCell = el('td');
        const remove = button('✕', 'btn-ghost btn-icon btn-danger-text', () => {
            state.items.splice(index, 1);
            renderItems();
            $('sku-input').focus();
        });
        remove.setAttribute('aria-label', `${index + 1}번째 줄 삭제`);
        actionCell.appendChild(remove);
        tr.appendChild(actionCell);

        // 입력할 때마다 상태·금액·재고 경고를 갱신한다 (줄 전체를 다시 그리지 않아 커서가 유지된다)
        const refresh = () => {
            const q = intValue(qty);
            item.quantity = q === null || Number.isNaN(q) ? qty.value : q;
            item.unitPrice = price.value.trim();
            updateRow(tr, item);
            renderTotal();
        };
        qty.addEventListener('input', refresh);
        price.addEventListener('input', refresh);
        // Enter → 다음 상품 검색 (키보드만으로 연속 입력)
        [qty, price].forEach((input) => input.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') {
                e.preventDefault();
                $('sku-input').focus();
            }
        }));
        applyLastPrice(tr, item);
        updateRow(tr, item);
        return tr;
    }

    function numberInput(className, label, min, max) {
        const input = el('input', 'input input-num ' + className);
        input.type = 'number';
        input.min = String(min);
        input.max = String(max);
        input.step = '1';
        input.inputMode = 'numeric';
        input.setAttribute('aria-label', label);
        return input;
    }

    /** 줄의 단가(입력값, 없으면 판매가) — 숫자가 아니면 null */
    function effectivePrice(item) {
        if (item.unitPrice === '') {
            return item.salePrice === null || item.salePrice === undefined ? null : Number(item.salePrice);
        }
        return /^\d+$/.test(item.unitPrice) ? Number(item.unitPrice) : null;
    }

    function lineAmount(item) {
        const price = effectivePrice(item);
        return Number.isInteger(item.quantity) && price !== null ? item.quantity * price : null;
    }

    function updateRow(tr, item) {
        const amount = lineAmount(item);
        tr.querySelector('.item-amount').textContent = amount === null ? '-' : formatNumber(amount);
        const short = item.stock !== null && Number.isInteger(item.quantity) && item.quantity > item.stock;
        tr.querySelector('.item-stock-warn').hidden = !short;
        tr.classList.toggle('is-short', short);
    }

    function renderTotal() {
        const total = state.items.reduce((sum, item) => sum + (lineAmount(item) || 0), 0);
        $('form-total').textContent = formatNumber(total);
    }

    // ===== 저장 =====

    /** 화면 입력 검사 — 서버도 같은 규칙으로 다시 검사한다. 문제가 있으면 [{ field, reason }] */
    function validate() {
        const errors = [];
        if (!state.customer) {
            errors.push({ field: 'customerId', reason: '거래처를 목록에서 골라 주세요.' });
        }
        if (!$('order-date').value) {
            errors.push({ field: 'orderDate', reason: '판매일을 입력해 주세요.' });
        }
        if (state.items.length === 0) {
            errors.push({ field: 'items', reason: '품목을 1개 이상 추가해 주세요.' });
        }
        state.items.forEach((item, i) => {
            if (!Number.isInteger(item.quantity) || item.quantity < 1 || item.quantity > MAX_QUANTITY) {
                errors.push({ field: `items[${i}].quantity`, reason: `수량은 1 ~ ${formatNumber(MAX_QUANTITY)} 사이 정수로 입력해 주세요.` });
            }
            if (item.unitPrice !== '' && (!/^\d+$/.test(item.unitPrice) || Number(item.unitPrice) > MAX_PRICE)) {
                errors.push({ field: `items[${i}].unitPrice`, reason: '단가는 0 ~ 1억 원 사이 정수로 입력하거나 비워 주세요.' });
            }
        });
        return errors;
    }

    function requestBody() {
        return {
            customerId: state.customer.customerId,
            orderDate: $('order-date').value,
            memo: $('order-memo').value.trim() || null,
            items: state.items.map((item) => ({
                skuId: item.skuId,
                quantity: item.quantity,
                unitPrice: item.unitPrice === '' ? null : Number(item.unitPrice)
            }))
        };
    }

    async function save(confirmAfter) {
        if (state.saving || state.locked) {
            return;
        }
        clearErrors();
        const errors = validate();
        if (errors.length) {
            showErrors({ detail: '입력값을 확인해 주세요.', errors });
            return;
        }
        setSaving(true);
        let saved;
        try {
            saved = orderId
                ? await window.api.put('/api/v1/sales-orders/' + orderId, requestBody(), { silent: true })
                : await window.api.post('/api/v1/sales-orders', requestBody(), { silent: true });
        } catch (e) {
            setSaving(false);
            showErrors(e);
            return;
        }

        if (!confirmAfter) {
            goDetail(saved.orderId, { type: 'success', message: `판매 ${saved.orderNo} 를 임시 저장했습니다.` });
            return;
        }
        try {
            await window.api.patch('/api/v1/sales-orders/' + saved.orderId, { status: 'CONFIRMED' }, { silent: true });
            goDetail(saved.orderId, { type: 'success', message: `판매 ${saved.orderNo} 를 확정했습니다. 재고가 줄었습니다.` });
        } catch (e) {
            // 저장은 되었고 확정만 실패 — 상세 화면에서 문제 품목을 보여 준다
            goDetail(saved.orderId, {
                type: 'error',
                message: `판매 ${saved.orderNo} 는 임시 저장되었지만 확정하지 못했습니다.`,
                error: { detail: e.detail, errors: e.errors }
            });
        }
    }

    function goDetail(id, flash) {
        try {
            window.sessionStorage.setItem(FLASH_KEY, JSON.stringify({ orderId: id, ...flash }));
        } catch (ignored) {
            // 저장소를 못 쓰는 브라우저면 안내 없이 이동만
        }
        window.location.assign('/sales-orders/' + id);
    }

    function setSaving(saving) {
        state.saving = saving;
        $('save-draft').disabled = saving;
        $('save-confirm').disabled = saving;
    }

    // ===== 오류 표시 =====

    /** 서버·화면 오류를 아래 상자에 보여 주고, 해당 칸에 빨간 테두리. 품목 오류는 "n번째 줄:" 을 붙인다 */
    function showErrors(error) {
        const box = $('form-error');
        box.replaceChildren(el('p', 'form-error-text', error.detail || '저장하지 못했습니다. 잠시 후 다시 시도해 주세요.'));
        const list = el('ul', 'form-error-list');
        (error.errors || []).forEach((e) => {
            const m = /^items\[(\d+)]\.(\w+)$/.exec(e.field || '');
            list.appendChild(el('li', null, m ? `${Number(m[1]) + 1}번째 줄: ${e.reason}` : e.reason));
            markInvalid(e.field, m);
        });
        if (list.children.length) {
            box.appendChild(list);
        }
        box.hidden = false;
        box.scrollIntoView({ block: 'nearest' });
    }

    function markInvalid(field, itemMatch) {
        let input = null;
        if (itemMatch) {
            const row = $('item-rows').children[Number(itemMatch[1])];
            const cls = { quantity: '.item-qty', unitPrice: '.item-price' }[itemMatch[2]];
            input = row && cls ? row.querySelector(cls) : null;
            if (row) {
                row.classList.add('is-error');
            }
        } else {
            input = { customerId: $('customer-input'), orderDate: $('order-date'), memo: $('order-memo'), items: $('sku-input') }[field] || null;
        }
        if (input) {
            input.setAttribute('aria-invalid', 'true');
        }
    }

    function clearErrors() {
        window.ui.clearError($('form-error'));
        document.querySelectorAll('#order-form [aria-invalid]').forEach((n) => n.removeAttribute('aria-invalid'));
        document.querySelectorAll('#item-rows .is-error').forEach((n) => n.classList.remove('is-error'));
    }

    // ===== 수정 화면: 기존 판매 불러오기 =====

    async function loadForEdit() {
        let order;
        try {
            order = await window.api.get('/api/v1/sales-orders/' + orderId, { silent: true });
        } catch (e) {
            lock(e.status === 404 ? '판매를 찾을 수 없습니다. 이미 삭제되었을 수 있습니다.' : (e.detail || '판매를 불러오지 못했습니다.'));
            return;
        }
        if (order.status !== 'DRAFT') {
            lock(`판매 ${order.orderNo} 는 ${order.status === 'CONFIRMED' ? '확정' : '취소'}되어 수정할 수 없습니다. 임시 저장 판매만 수정할 수 있습니다.`);
            return;
        }
        setCustomer({ customerId: order.customerId, label: `${order.salonName} (${order.customerCode})` });
        $('order-date').value = order.orderDate;
        $('order-memo').value = order.memo || '';
        state.items = order.items.map((i) => ({
            skuId: i.skuId, skuCode: i.skuCode, productName: i.productName, optionName: i.optionName,
            stock: null, salePrice: i.basePrice, quantity: i.quantity, unitPrice: String(i.unitPrice), lastPrice: null
        }));
        renderItems();
        loadStocks();
    }

    /** 수정 화면의 현재고 — 옵션마다 재고 API 로 (실패한 줄은 "-") */
    async function loadStocks() {
        await Promise.all(state.items.map(async (item) => {
            try {
                const inv = await window.api.get('/api/v1/inventories/' + item.skuId, { silent: true });
                item.stock = inv.quantity;
                item.salePrice = inv.salePrice;
            } catch (ignored) {
                item.stock = null;
            }
        }));
        renderItems();
        loadLastPrices(); // 수정 화면도 지난번 판매 단가를 보여 준다 (지금 수정 중인 임시 저장 판매는 기준에서 빠진다)
    }

    /** 수정할 수 없는 판매 — 안내하고 입력·저장을 막는다 */
    function lock(message) {
        state.locked = true;
        $('form-locked').textContent = message;
        $('form-locked').hidden = false;
        $('order-form').querySelectorAll('input, textarea, button').forEach((n) => { n.disabled = true; });
    }

    function today() {
        const d = new Date();
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    // ===== 이벤트 연결 =====

    $('save-draft').addEventListener('click', () => save(false));
    $('save-confirm').addEventListener('click', () => save(true));
    // 폼 안에서 Enter 로 제출되지 않게 한다 (Enter 는 자동완성 선택·다음 칸 이동에 쓴다)
    $('order-form').addEventListener('submit', (event) => event.preventDefault());

    // ===== 시작 =====

    if (orderId) {
        loadForEdit();
    } else {
        $('order-date').value = today();
        $('customer-input').focus();
    }
})(window, document);
