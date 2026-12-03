/*
 * 재고 이력 화면 스크립트 — T05-04 (설계: docs/menus/M06-inventory.md 2·3장, F-INV-04)
 *
 * - 목록: GET /api/v1/inventory-transactions (검색어·기간·유형·옵션, 페이지) — 최신순 고정
 * - 기간 기본값: 최근 30일 (오늘 포함). 날짜는 브라우저 날짜, 서버는 한국 날짜로 해석한다
 * - 주소에 ?skuId= 가 있으면 그 옵션만 (재고 현황의 [이력] 버튼) — [전체 옵션 보기] 로 해제
 * - 이력은 원장이라 수정·삭제 동작이 없다
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, formatNumber, emptyRow } = window.ui;
    const $ = (id) => document.getElementById(id);

    const TYPE_LABEL = {
        INBOUND: '입고', SALE_OUT: '판매 출고', SALE_CANCEL_IN: '판매 취소 입고', ADJUST_IN: '조정 증가', ADJUST_OUT: '조정 감소'
    };
    const REASON_LABEL = { DAMAGED: '파손', LOST: '분실', EXPIRED: '유통기한 폐기', STOCKTAKE: '실사 차이', SAMPLE: '샘플 증정', ETC: '기타' };
    const COLUMN_COUNT = 8;
    const DEFAULT_DAYS = 30;

    /** 주소의 옵션 ID (숫자만 받는다) */
    const params = new URLSearchParams(window.location.search);
    const skuParam = /^\d+$/.test(params.get('skuId') || '') ? params.get('skuId') : '';

    const state = { page: 0, size: 20, keyword: '', from: '', to: '', txnType: '', skuId: skuParam };

    // ===== 목록 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/inventory-transactions', {
                query: {
                    keyword: state.keyword, from: state.from, to: state.to, txnType: state.txnType, skuId: state.skuId,
                    page: state.page, size: state.size
                }
            });
            renderRows(page);
            renderPagination(page);
            renderSkuFilter(page);
        } catch (e) {
            // 기간 1년 초과 등 서버 오류 문구는 api.js 가 공통 알림으로 보여 준다
            $('history-rows').replaceChildren(emptyRow('이력을 불러오지 못했습니다.', COLUMN_COUNT));
        }
    }

    function renderRows(page) {
        const tbody = $('history-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 이력이 없습니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(historyRow));
    }

    function historyRow(h) {
        const tr = el('tr', h.skuDeleted ? 'history-row is-deleted' : 'history-row');
        tr.appendChild(el('td', 'col-muted', formatDateTime(h.createdAt)));
        tr.appendChild(el('td', 'col-code', h.skuCode));

        const nameCell = el('td', 'col-name');
        nameCell.appendChild(document.createTextNode(h.productName));
        if (h.optionName) {
            nameCell.appendChild(el('span', 'inventory-option', ' / ' + h.optionName));
        }
        if (h.skuDeleted) {
            nameCell.appendChild(el('span', 'tag tag-muted', '삭제됨'));
        }
        tr.appendChild(nameCell);

        tr.appendChild(el('td', null, TYPE_LABEL[h.txnType] || h.txnType));
        const signed = h.signedQuantity;
        tr.appendChild(el('td', 'col-num ' + (signed >= 0 ? 'qty-plus' : 'qty-minus'), (signed >= 0 ? '+' : '−') + formatNumber(Math.abs(signed))));
        tr.appendChild(el('td', 'col-num', formatNumber(h.quantityAfter)));
        tr.appendChild(el('td', 'history-note', note(h)));
        tr.appendChild(el('td', 'col-muted', h.createdByName || '-'));
        return tr;
    }

    /** 내용 칸: 사유 · 매입처 · 판매 건 · 메모 (있는 것만) */
    function note(h) {
        const parts = [];
        if (h.reasonCode) {
            parts.push('사유: ' + (REASON_LABEL[h.reasonCode] || h.reasonCode));
        }
        if (h.supplierName) {
            parts.push('매입처: ' + h.supplierName);
        }
        if (h.refType === 'SALES_ORDER' && h.refId) {
            parts.push('판매 건 #' + h.refId);
        }
        if (h.memo) {
            parts.push(h.memo);
        }
        return parts.length ? parts.join(' · ') : '-';
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('history-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}건`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    /** 옵션 하나만 볼 때 위에 표시 — 이름은 받은 이력에서 (없으면 옵션 번호) */
    function renderSkuFilter(page) {
        $('sku-filter').hidden = !state.skuId;
        if (!state.skuId) {
            return;
        }
        const first = page.content[0];
        $('sku-filter-label').textContent = first
            ? `옵션 ${first.skuCode} ${first.productName}${first.optionName ? ' / ' + first.optionName : ''} 의 이력만 보는 중`
            : `선택한 옵션(#${state.skuId})의 이력만 보는 중`;
    }

    // ===== 날짜 =====

    function toDateValue(d) {
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    /** 기간 기본값: 오늘 포함 최근 30일 */
    function setDefaultPeriod() {
        const today = new Date();
        const start = new Date(today.getFullYear(), today.getMonth(), today.getDate() - (DEFAULT_DAYS - 1));
        $('search-from').value = toDateValue(start);
        $('search-to').value = toDateValue(today);
    }

    function formatDateTime(value) {
        if (!value) {
            return '-';
        }
        const d = new Date(value);
        if (Number.isNaN(d.getTime())) {
            return value;
        }
        const pad = (n) => String(n).padStart(2, '0');
        return `${toDateValue(d)} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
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
        state.txnType = $('search-type').value;
        state.page = 0;
        return true;
    }

    // ===== 이벤트 연결 =====

    $('history-search').addEventListener('submit', (event) => {
        event.preventDefault();
        if (applySearchForm()) {
            load();
        }
    });
    $('search-reset').addEventListener('click', () => {
        $('history-search').reset();
        setDefaultPeriod();
        applySearchForm();
        load();
    });
    $('sku-filter-clear').addEventListener('click', () => {
        state.skuId = '';
        state.page = 0;
        window.history.replaceState(null, '', window.location.pathname); // 주소의 ?skuId= 도 지운다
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
    load();
})(window, document);
