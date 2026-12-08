/*
 * 판매 상세 화면 스크립트 — T06-04 (설계: docs/menus/M05-sales.md 1·3장, F-SAL-03·04·05)
 *
 * - 조회: GET /api/v1/sales-orders/{id} (없으면 "판매를 찾을 수 없습니다")
 * - 상태별 버튼: 임시 저장 → [수정](/edit 화면)·[삭제](DELETE)·[확정](PATCH CONFIRMED) / 확정 → [명세서 인쇄](새 탭, T06-05)·[판매 취소](PATCH CANCELED + 사유)
 * - 확정 실패(재고 부족 409·판매중지 옵션 409·비활성 거래처 409)는 위 오류 상자에 문구와 사유를 보여 주고,
 *   errors[].field 의 items[n] 으로 해당 품목 줄을 강조한다 (예: "재고 부족 — OO 염모제 7N: 요청 3개, 현재 1개")
 * - [판매 취소]는 모두에게 보인다. 일반 사용자가 남의 판매를 취소하면 서버의 403 문구를 대화상자에 보여 준다 (사용자 결정)
 * - 등록 화면에서 넘어온 결과(sessionStorage 'mirae.sales.flash')는 한 번 보여 주고 지운다
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, formatNumber, showError, clearError, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const FLASH_KEY = 'mirae.sales.flash';
    /** 상태 → [표시 문구, 태그 색] */
    const STATUS = { DRAFT: ['임시 저장', 'tag-warning'], CONFIRMED: ['확정', 'tag-success'], CANCELED: ['취소', 'tag-muted'] };
    const UNIT_LABEL = { EA: '개', BOTTLE: '병', BOX: '박스', SET: '세트' };

    const orderId = $('order-detail-page').dataset.orderId;
    const url = '/api/v1/sales-orders/' + orderId;
    let order = null;
    let busy = false;

    // ===== 조회·표시 =====

    async function load() {
        try {
            render(await window.api.get(url, { silent: true }));
        } catch (e) {
            if (e.status === 404) {
                $('detail-missing').hidden = false;
            } else {
                showError($('detail-error'), e);
            }
        }
    }

    function render(o) {
        order = o;
        $('detail-order-no').textContent = o.orderNo;
        const [label, cls] = STATUS[o.status] || [o.status, 'tag-muted'];
        const tag = el('span', 'tag ' + cls, label);
        $('detail-status').replaceChildren(tag);

        const customer = el('a', null, `${o.salonName} (${o.customerCode})`);
        customer.href = '/sales-orders?customerId=' + o.customerId;
        customer.title = '이 거래처의 판매 목록 보기';
        $('detail-customer').replaceChildren(customer);
        $('detail-order-date').textContent = o.orderDate;
        $('detail-memo').textContent = o.memo || '-';
        $('detail-created').textContent = who(o.createdAt, o.createdByName);
        $('detail-updated').textContent = who(o.updatedAt, null);
        $('detail-confirmed').textContent = o.confirmedAt ? who(o.confirmedAt, o.confirmedByName) : '-';
        $('detail-canceled').textContent = o.canceledAt
            ? `${who(o.canceledAt, o.canceledByName)} · 사유: ${o.cancelReason || '-'}`
            : '-';

        $('item-rows').replaceChildren(...o.items.map(itemRow));
        $('amount-supply').textContent = formatNumber(o.supplyAmount) + ' 원';
        $('amount-vat').textContent = formatNumber(o.vatAmount) + ' 원';
        $('amount-total').textContent = formatNumber(o.totalAmount) + ' 원';

        // 상태별 버튼 — 화면 표시는 편의일 뿐, 실제 판단은 서버가 한다 (상태 409, 취소 권한 403)
        const draft = o.status === 'DRAFT';
        $('btn-edit').hidden = !draft;
        $('btn-delete').hidden = !draft;
        $('btn-confirm').hidden = !draft;
        $('btn-cancel').hidden = o.status !== 'CONFIRMED';
        $('btn-statement').hidden = o.status !== 'CONFIRMED'; // 거래명세서는 확정 건만 (T06-05)

        $('detail-card').hidden = false;
        $('items-card').hidden = false;
    }

    function itemRow(item) {
        const tr = el('tr', 'order-item-row');
        tr.dataset.lineNo = String(item.lineNo);
        tr.appendChild(el('td', 'col-no', String(item.lineNo)));
        tr.appendChild(el('td', 'col-code', item.skuCode));
        const name = el('td', 'col-name', item.productName);
        if (item.optionName) {
            name.appendChild(el('span', 'inventory-option', ' / ' + item.optionName));
        }
        // 단가를 판매가와 다르게 넣은 줄은 표시 (할인·특가 확인용)
        if (item.basePrice !== null && Number(item.basePrice) !== Number(item.unitPrice)) {
            name.appendChild(el('span', 'tag tag-info', `판매가 ${formatNumber(item.basePrice)}원과 다름`));
        }
        tr.appendChild(name);
        tr.appendChild(el('td', 'col-muted', [item.spec, UNIT_LABEL[item.unit] || item.unit].filter(Boolean).join(' · ') || '-'));
        tr.appendChild(el('td', 'col-num', formatNumber(item.quantity)));
        tr.appendChild(el('td', 'col-num', formatNumber(item.unitPrice)));
        tr.appendChild(el('td', 'col-num', formatNumber(item.amount)));
        return tr;
    }

    /** "2026-12-08 14:30 · 홍길동" (이름이 없으면 일시만) */
    function who(at, name) {
        return [formatDateTime(at), name].filter(Boolean).join(' · ') || '-';
    }

    function formatDateTime(value) {
        if (!value) {
            return '';
        }
        const d = new Date(value);
        if (Number.isNaN(d.getTime())) {
            return value;
        }
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
    }

    // ===== 오류 표시 (품목 줄 강조) =====

    /** 오류 상자 + errors[].field 의 items[n] 줄에 사유 표시 */
    function showOrderError(error) {
        clearRowProblems();
        showError($('detail-error'), error);
        (error.errors || []).forEach((e) => {
            const m = /^items\[(\d+)]/.exec(e.field || '');
            const row = m ? $('item-rows').querySelector(`tr[data-line-no="${Number(m[1]) + 1}"]`) : null;
            if (row) {
                row.classList.add('is-error');
                row.querySelector('.col-name').appendChild(el('span', 'row-problem', e.reason));
            }
        });
        $('detail-error').scrollIntoView({ block: 'nearest' });
    }

    function clearRowProblems() {
        clearError($('detail-error'));
        $('item-rows').querySelectorAll('.row-problem').forEach((n) => n.remove());
        $('item-rows').querySelectorAll('.is-error').forEach((n) => n.classList.remove('is-error'));
    }

    // ===== 확정·삭제·취소 =====

    async function confirmOrder() {
        if (busy || !order) {
            return;
        }
        if (!window.confirm(`판매 ${order.orderNo} 를 확정할까요?\n품목 수량만큼 재고가 줄어듭니다.`)) {
            return;
        }
        busy = true;
        try {
            const updated = await window.api.patch(url, { status: 'CONFIRMED' }, { silent: true });
            clearRowProblems();
            render(updated);
            window.notify?.success(`판매 ${updated.orderNo} 를 확정했습니다. 재고가 줄었습니다.`);
        } catch (e) {
            showOrderError(e);
        } finally {
            busy = false;
        }
    }

    async function deleteOrder() {
        if (busy || !order) {
            return;
        }
        if (!window.confirm(`임시 저장 판매 ${order.orderNo} 를 삭제할까요?\n삭제하면 되돌릴 수 없습니다.`)) {
            return;
        }
        busy = true;
        try {
            await window.api.delete(url, { silent: true });
            window.location.assign('/sales-orders');
        } catch (e) {
            showOrderError(e);
            busy = false;
        }
    }

    function openCancelDialog() {
        if (!order) {
            return;
        }
        $('cancel-reason').value = '';
        clearError($('cancel-error'));
        $('cancel-dialog').showModal();
        $('cancel-reason').focus();
    }

    async function submitCancel(event) {
        event.preventDefault();
        if (busy) {
            return;
        }
        const reason = $('cancel-reason').value.trim();
        if (!reason) {
            showError($('cancel-error'), { detail: '취소 사유를 입력해 주세요.' });
            $('cancel-reason').focus();
            return;
        }
        busy = true;
        $('cancel-submit').disabled = true;
        try {
            const updated = await window.api.patch(url, { status: 'CANCELED', cancelReason: reason }, { silent: true });
            $('cancel-dialog').close();
            clearRowProblems();
            render(updated);
            window.notify?.success(`판매 ${updated.orderNo} 를 취소했습니다. 재고가 다시 늘었습니다.`);
        } catch (e) {
            // 남의 판매(일반 사용자) 403, 이미 취소됨 409 등 — 서버 문구를 그대로 보여 준다
            showError($('cancel-error'), e);
        } finally {
            busy = false;
            $('cancel-submit').disabled = false;
        }
    }

    // ===== 등록 화면에서 넘어온 결과 =====

    function readFlash() {
        let flash = null;
        try {
            flash = JSON.parse(window.sessionStorage.getItem(FLASH_KEY) || 'null');
            window.sessionStorage.removeItem(FLASH_KEY);
        } catch (ignored) {
            return null;
        }
        return flash && String(flash.orderId) === String(orderId) ? flash : null;
    }

    function showFlash(flash) {
        if (!flash) {
            return;
        }
        if (flash.type === 'success') {
            window.notify?.success(flash.message);
        } else {
            window.notify?.error(flash.message, '확정 실패');
            if (flash.error) {
                showOrderError(flash.error);
            }
        }
    }

    // ===== 이벤트 연결·시작 =====

    $('btn-confirm').addEventListener('click', confirmOrder);
    $('btn-delete').addEventListener('click', deleteOrder);
    $('btn-cancel').addEventListener('click', openCancelDialog);
    $('cancel-form').addEventListener('submit', submitCancel);
    bindDialogClose();

    const flash = readFlash();
    load().then(() => showFlash(flash));
})(window, document);
